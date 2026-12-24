package com.example.trade;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author hupesom
 * @create 2026-12-24 12:54
 * @description
 * 向hyperloglog中添加100万条数据，看内存占用和统计效果如何
 */
@SpringBootTest
class UVTest {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void testHyperLogLog() {
        String key = "hll:uv:test";
        stringRedisTemplate.delete(key); // 清掉旧数据

        int batchSize = 1000;
        int total = 1_000_000;
        String[] users = new String[batchSize];

        for (int i = 0; i < total; i++) {
            users[i % batchSize] = "user_" + i;

            // 一批满了才提交：最后一次下标是 batchSize-1
            if (i % batchSize == batchSize - 1) {
                stringRedisTemplate.opsForHyperLogLog().add(key, users);
            }
        }

        Long size = stringRedisTemplate.opsForHyperLogLog().size(key);
        System.out.println("hll size = " + size);

        // 断言允许误差，比如 ±2%
        assertTrue(size >= 980_000 && size <= 1_020_000, "HLL 估算误差应该在合理范围");

        stringRedisTemplate.delete(key); // 清理
    }
}