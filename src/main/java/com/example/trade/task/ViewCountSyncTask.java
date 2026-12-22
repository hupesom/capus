package com.example.trade.task;

import com.example.trade.mapper.GoodsMapper;
import com.example.trade.utils.RedisKeys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把 Redis 里实时累加的浏览量批量刷回 MySQL。
 */
@Component
@Slf4j
public class ViewCountSyncTask {

    /**
     * 一批最多 200 个商品：一条 SQL 不会太长，网络往返又比逐条少得多
     */
    private static final int BATCH_SIZE = 200;

    /**
     * 原子取出当前浏览量，并把 Redis 计数清零。
     */
    private static final DefaultRedisScript<Long> TAKE_SCRIPT =
            new DefaultRedisScript<>(
                    """
                            local v = tonumber(redis.call('get', KEYS[1]) or '0')
                            if v <= 0 then
                                return 0
                            end
                            redis.call('decrby', KEYS[1], v)
                            return v
                            """,
                    Long.class
            );

    /**
     * 刷库结束后决定 dirty 集合是否还保留商品 id。
     * <p>
     * 如果刷库期间又来了新浏览，Redis 计数会大于 0，
     * 此时必须重新 SADD，不能直接 SREM。
     */
    private static final DefaultRedisScript<Long> FINALIZE_SCRIPT =
            new DefaultRedisScript<>(
                    """
                            local v = tonumber(redis.call('get', KEYS[1]) or '0')
                            if v > 0 then
                                redis.call('sadd', KEYS[2], ARGV[1])
                            else
                                redis.call('srem', KEYS[2], ARGV[1])
                            end
                            return v
                            """,
                    Long.class
            );

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private GoodsMapper goodsMapper;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)
    public void sync() {
        Set<String> ids = stringRedisTemplate.opsForSet()
                .members(RedisKeys.GOODS_VIEW_DIRTY);

        if (ids == null || ids.isEmpty()) {
            return;
        }

        // Set 没有顺序，拷成 List 才能按下标切成一批一批
        List<String> all = new ArrayList<>(ids);
        for (int from = 0; from < all.size(); from += BATCH_SIZE) {
            int to = Math.min(from + BATCH_SIZE, all.size());
            syncChunk(all.subList(from, to));
        }
    }

    /**
     * 处理一批：TAKE 取增量 → 一条批量 update 落库 → 逐条决定 dirty 去留；
     * 任何一步失败都把这一批已经取走的增量加回 Redis，下一轮重试。
     */
    private void syncChunk(List<String> chunk) {
        // ① TAKE：把这批每个商品当前要刷的增量原子取走，攒进 deltas（key=商品 id，value=增量）
        Map<Long, Long> deltas = new LinkedHashMap<>();
        for (String id : chunk) {
            String viewKey = RedisKeys.GOODS_VIEW + id;
            try {
                Long delta = stringRedisTemplate.execute(
                        TAKE_SCRIPT,
                        Collections.singletonList(viewKey)
                );

                if (delta == null || delta <= 0) {
                    // 没有待刷的量（计数就是 0），按老逻辑判断要不要摘脏
                    finalizeDirty(id, viewKey);
                    continue;
                }

                deltas.put(Long.valueOf(id), delta);
            } catch (RuntimeException e) {
                // TAKE 中途出错：已经取走的加回去，没取走的没动
                restore(deltas);
                log.error("浏览量 TAKE 失败, goodsId={}", id, e);
                return;
            }
        }

        if (deltas.isEmpty()) {
            return;
        }

        // ② 一条批量 update：每个商品加自己的 delta
        int rows;
        try {
            rows = goodsMapper.batchAddViewCount(deltas);
        } catch (RuntimeException e) {
            // 写库失败：这一批的增量逐个加回 Redis；dirty 没被 srem，下一轮还会被取到
            restore(deltas);
            log.error("浏览量批量回写失败, size={}", deltas.size(), e);
            return;
        }

        // ③ 全部命中：rows 等于这一批的 id 数 → 逐个重新判断 dirty
        if (rows >= deltas.size()) {
            for (Long id : deltas.keySet()) {
                String sid = String.valueOf(id);
                finalizeDirty(sid, RedisKeys.GOODS_VIEW + sid);
            }
            return;
        }

        // ④ rows 少了：这一批里有商品已经被删（或没有这条）→ 补查一次哪些还在
        List<Long> existing = goodsMapper.selectExistingIds(new ArrayList<>(deltas.keySet()));
        Set<Long> exists = existing == null ? Collections.emptySet() : new HashSet<>(existing);
        for (Long id : deltas.keySet()) {
            String sid = String.valueOf(id);
            String viewKey = RedisKeys.GOODS_VIEW + sid;
            if (exists.contains(id)) {
                finalizeDirty(sid, viewKey);
            } else {
                // 商品没了，计数没有归属：删 key + 从 dirty 摘掉
                stringRedisTemplate.delete(viewKey);
                stringRedisTemplate.opsForSet()
                        .remove(RedisKeys.GOODS_VIEW_DIRTY, sid);
            }
        }
    }

    /**
     * 把一批已经 TAKE 走、但没写进 MySQL 的增量加回 Redis（只加这一批）
     */
    private void restore(Map<Long, Long> deltas) {
        for (Map.Entry<Long, Long> e : deltas.entrySet()) {
            try {
                stringRedisTemplate.opsForValue()
                        .increment(RedisKeys.GOODS_VIEW + e.getKey(), e.getValue());
            } catch (RuntimeException ex) {
                log.error("浏览量回补失败, goodsId={}, delta={}", e.getKey(), e.getValue(), ex);
            }
        }
    }

    private void finalizeDirty(String id, String viewKey) {
        stringRedisTemplate.execute(
                FINALIZE_SCRIPT,
                Arrays.asList(viewKey, RedisKeys.GOODS_VIEW_DIRTY),
                id
        );
    }
}