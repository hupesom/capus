package com.example.trade.task;

import com.example.trade.mapper.GoodsMapper;
import com.example.trade.utils.RedisKeys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;

/**
 * 把 Redis 里实时累加的浏览量批量刷回 MySQL。
 */
@Component
@Slf4j
public class ViewCountSyncTask {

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
     *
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

        for (String id : ids) {
            String viewKey = RedisKeys.GOODS_VIEW + id;

            try {
                Long delta = stringRedisTemplate.execute(
                        TAKE_SCRIPT,
                        Collections.singletonList(viewKey)
                );

                if (delta == null || delta <= 0) {
                    finalizeDirty(id, viewKey);
                    continue;
                }

                int rows;

                try {
                    rows = goodsMapper.addViewCount(
                            Long.valueOf(id),
                            delta.intValue()
                    );
                } catch (RuntimeException e) {
                    // 写数据库失败，把取走的浏览计数还回 Redis
                    stringRedisTemplate.opsForValue()
                            .increment(viewKey, delta);
                    throw e;
                }

                if (rows == 0) {
                    // 商品已经被删除，计数没有归属
                    stringRedisTemplate.delete(viewKey);
                    stringRedisTemplate.opsForSet()
                            .remove(RedisKeys.GOODS_VIEW_DIRTY, id);
                } else {
                    // 刷库期间可能又产生了新浏览，要重新判断 dirty
                    finalizeDirty(id, viewKey);
                }
            } catch (Exception e) {
                log.error("浏览量刷回失败, goodsId={}", id, e);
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