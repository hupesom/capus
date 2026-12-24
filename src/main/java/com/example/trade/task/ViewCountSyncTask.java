package com.example.trade.task;

import com.example.trade.mapper.GoodsMapper;
import com.example.trade.utils.RedisKeys;
import jakarta.annotation.PreDestroy;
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
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 把 Redis 里实时累加的浏览量批量刷回 MySQL。
 * 第二刀：每批交给有界线程池并行跑，本轮等所有批次结束才返回。
 */
@Component
@Slf4j
public class ViewCountSyncTask {

    /**
     * 一批最多 200 个商品：一条 SQL 不会太长，网络往返又比逐条少得多
     */
    private static final int BATCH_SIZE = 200;

    /**
     * 批量回写专用线程池：core 2 / max 4 / 有界队列 100 / 满了直接抛 AbortPolicy
     * 线程名 view-sync-N，日志和 jstack 里一眼能认出是谁
     */
    private final ThreadPoolExecutor syncPool = new ThreadPoolExecutor(
            2, 4, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100),
            new ThreadFactory() {
                private final AtomicInteger seq = new AtomicInteger(1);

                @Override
                public Thread newThread(Runnable r) {
                    return new Thread(r, "view-sync-" + seq.getAndIncrement());
                }
            },
            new ThreadPoolExecutor.AbortPolicy()
    );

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
     * 刷库结束后决定 dirty 集合是否还保留商品 id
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
        List<Future<?>> futures = new ArrayList<>();

        for (int from = 0; from < all.size(); from += BATCH_SIZE) {
            int to = Math.min(from + BATCH_SIZE, all.size());
            // subList 是原 List 的视图，要交给别的线程执行，先拷成独立的一份
            List<String> chunk = new ArrayList<>(all.subList(from, to));
            try {
                futures.add(syncPool.submit(() -> syncChunk(chunk)));
            } catch (RejectedExecutionException e) {
                // 被拒时这块还没 TAKE，id 都还在 dirty 里，下一轮再来
                log.error("浏览量回写被线程池拒绝, chunkSize={}", chunk.size(), e);
            }
        }

        // 本轮所有批次都结束才返回：fixedDelay 从返回之后开始算 60 秒，不会上一轮没完下一轮又来
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("等待浏览量回写批次被中断", e);
                return;
            } catch (ExecutionException e) {
                // syncChunk 已兜住 TAKE 与批量 update 的异常；能到这里的多半是 finalize 阶段出错。
                // 此时库已加过，id 还在 dirty、计数为 0：下一轮 TAKE 拿到 0 → 重新 finalize，不会重复加库。
                log.error("浏览量回写批次异常", e.getCause());
            }
        }
    }

    /**
     * 处理一批：TAKE 取增量 → 一条批量 update 落库 → 逐条决定 dirty 去留；
     * 任何一步失败都把这一批已经取走的增量加回 Redis，下一轮重试。
     *
     * “摘脏”＝对dirty执行SREM即把id从名单里删掉。它跟计数器、跟数据库字段都没关系。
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

    /**
     * 停机时收池：先 shutdown 不再接新任务，等 30 秒让在跑的批次收尾，超时才强停。
     */
    @PreDestroy
    public void closePool() {
        syncPool.shutdown();
        try {
            if (!syncPool.awaitTermination(30, TimeUnit.SECONDS)) {
                syncPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            syncPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}