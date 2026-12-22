package com.example.trade;

import com.example.trade.task.ViewCountSyncTask;
import com.example.trade.utils.RedisKeys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 浏览量回写链路测试：Redis 里攒的增量 -> ViewCountSyncTask.sync() -> MySQL goods.view_count。
 * 直接调一次 sync()，不依赖 60 秒的 @Scheduled，也不 sleep。
 */
@SpringBootTest
class ViewCountSyncTest {

    @Autowired
    private ViewCountSyncTask viewCountSyncTask;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** 直接插一条在售商品并拿回自增主键，不依赖 goodsMapper.mine() 的排序 */
    private long insertGoods(String title) {
        String sql = "insert into goods(title,description,price,category_id,seller_id,status,view_count,create_user) "
                + "values (?,?,?,?,?,1,0,?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, title);
            ps.setString(2, "浏览量回写测试用");
            ps.setBigDecimal(3, new BigDecimal("1.00"));
            ps.setLong(4, 1L);
            ps.setInt(5, 1);
            ps.setInt(6, 1);
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    private int viewCountInDb(long goodsId) {
        Integer v = jdbcTemplate.queryForObject(
                "select view_count from goods where id = ?", Integer.class, goodsId);
        return v == null ? 0 : v;
    }

    @Test
    @DisplayName("浏览量回写：Redis 里攒的增量刷回数据库，计数归 0，id 移出 dirty")
    void syncWritesViewCountBackToDb() {
        long goodsId = insertGoods("浏览量回写-正常");
        String idStr = String.valueOf(goodsId);
        String viewKey = RedisKeys.GOODS_VIEW + idStr;
        try {
            // 1. 清掉可能残留的 Redis 状态
            stringRedisTemplate.delete(viewKey);
            stringRedisTemplate.opsForSet().remove(RedisKeys.GOODS_VIEW_DIRTY, idStr);

            // 2. 模拟 4 次浏览：INCR 4 次 + 把 id 放进 dirty 集合
            for (int i = 0; i < 4; i++) {
                stringRedisTemplate.opsForValue().increment(viewKey);
            }
            stringRedisTemplate.opsForSet().add(RedisKeys.GOODS_VIEW_DIRTY, idStr);

            int before = viewCountInDb(goodsId);

            // 3. 手动触发一次刷库，不等定时任务
            viewCountSyncTask.sync();

            // 4. 三条断言：库 +4、Redis 归 0、id 不在 dirty
            assertEquals(before + 4, viewCountInDb(goodsId),
                    "数据库浏览量应该加上 Redis 里攒的 4");
            assertEquals("0", stringRedisTemplate.opsForValue().get(viewKey),
                    "Redis 计数应该被扣回 0");
            assertFalse(Boolean.TRUE.equals(stringRedisTemplate.opsForSet()
                            .isMember(RedisKeys.GOODS_VIEW_DIRTY, idStr)),
                    "刷完的 id 应该移出 dirty");
        } finally {
            stringRedisTemplate.delete(viewKey);
            stringRedisTemplate.opsForSet().remove(RedisKeys.GOODS_VIEW_DIRTY, idStr);
            jdbcTemplate.update("delete from goods where id = ?", goodsId);
        }
    }

    @Test
    @DisplayName("浏览量回写：脏 id（库里没有）刷 0 行 -> 计数 key 被删、id 移出 dirty")
    void syncRemovesGhostIdFromDirty() {
        Long ghostId = jdbcTemplate.queryForObject(
                "select coalesce(max(id), 0) + 100000 from goods", Long.class);
        assertNotNull(ghostId);
        assertEquals(0, jdbcTemplate.queryForObject(
                        "select count(*) from goods where id = ?", Integer.class, ghostId),
                "前提：这个 id 在 goods 表里不存在");

        String idStr = String.valueOf(ghostId);
        String viewKey = RedisKeys.GOODS_VIEW + idStr;
        try {
            stringRedisTemplate.delete(viewKey);
            stringRedisTemplate.opsForValue().increment(viewKey);   // 计数给 1
            stringRedisTemplate.opsForSet().add(RedisKeys.GOODS_VIEW_DIRTY, idStr);
            assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey(viewKey)));

            viewCountSyncTask.sync();

            assertFalse(Boolean.TRUE.equals(stringRedisTemplate.opsForSet()
                            .isMember(RedisKeys.GOODS_VIEW_DIRTY, idStr)),
                    "不存在的 id 应该被移出 dirty");
            assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey(viewKey)),
                    "不存在的 id 的计数 key 应该被删掉");
        } finally {
            stringRedisTemplate.delete(viewKey);
            stringRedisTemplate.opsForSet().remove(RedisKeys.GOODS_VIEW_DIRTY, idStr);
        }
    }
}
