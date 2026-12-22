package com.example.trade;

import com.example.trade.except.BusinessException;
import com.example.trade.service.SecKillService;
import com.example.trade.utils.RedisKeys;
import com.example.trade.utils.ThreadLocalUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author hupesom
 * @create 2026-12-20 17:38
 * @description
 */

/**
 * 秒杀链路测试：prepare（Redis 库存 1）-> secKill（Lua 扣库存 + 防重复）-> ordersService.add（乐观锁）。
 */
@SpringBootTest
public  class SecKillFlowTest {

    @Autowired
    private SecKillService secKillService;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** 直接插一条商品并拿回自增主键；seller/create_user 固定为 1，测试买家从 2、3 开始 */
    private long insertGoods(String title, int status) {
        String sql = "insert into goods(title,description,price,category_id,seller_id,status,view_count,create_user) "
                + "values (?,?,?,?,?,?,0,?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, title);
            ps.setString(2, "秒杀测试用");
            ps.setBigDecimal(3, new BigDecimal("9.90"));
            ps.setLong(4, 1L);
            ps.setInt(5, 1);
            ps.setInt(6, status);
            ps.setInt(7, 1);
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    /** 模拟当前登录用户 */
    private void loginAs(int userId) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", userId);
        map.put("username", "tester" + userId);
        ThreadLocalUtil.set(map);
    }

    private int orderCount(long goodsId) {
        Integer c = jdbcTemplate.queryForObject(
                "select count(*) from orders where goods_id = ?", Integer.class, goodsId);
        return c == null ? 0 : c;

    }

    private int goodsStatus(long goodsId) {
        return jdbcTemplate.queryForObject(
                "select status from goods where id = ?", Integer.class, goodsId);
    }

    private void cleanRedis(long goodsId) {
        stringRedisTemplate.delete(RedisKeys.SECKILL_STOCK + goodsId);
        stringRedisTemplate.delete(RedisKeys.SECKILL_BUYERS + goodsId);
        stringRedisTemplate.delete(RedisKeys.GOODS_DETAIL + goodsId);
    }

    /** 清掉本次测试造的 Redis key、订单和商品 */
    private void cleanUp(long goodsId) {
        ThreadLocalUtil.remove();
        cleanRedis(goodsId);
        jdbcTemplate.update("delete from orders where goods_id = ?", goodsId);
        jdbcTemplate.update("delete from goods where id = ?", goodsId);
    }

    @Test
    @DisplayName("秒杀防超卖：库存只有 1，两个用户抢只有一个人成功")
    void onlyOneBuyerWins() {
        long goodsId = insertGoods("秒杀-防超卖", 1);
        try {
            cleanRedis(goodsId);
            loginAs(1);                       // 卖家发起秒杀，Redis 库存置 1
            secKillService.prepare(goodsId);

            int success = 0;
            int fail = 0;
            for (int buyer : new int[]{2, 3}) {
                loginAs(buyer);
                try {
                    String orderNo = secKillService.secKill(goodsId);
                    if (orderNo != null && !orderNo.isEmpty()) {
                        success++;
                    }
                } catch (BusinessException e) {
                    fail++;
                }
            }

            assertEquals(1, success, "两个人抢，只能成功一个");
            assertEquals(1, fail, "另一个人应该被拒");
            assertEquals(2, goodsStatus(goodsId), "商品应该变成已售出(2)");
            assertEquals(1, orderCount(goodsId), "orders 表只应多出 1 条");
        } finally {
            cleanUp(goodsId);
        }
    }

    @Test
    @DisplayName("秒杀重复参与：同一人连抢两次，第二次被拒且订单不增")
    void sameUserCannotBuyTwice() {
        long goodsId = insertGoods("秒杀-重复参与", 1);
        try {
            cleanRedis(goodsId);
            loginAs(1);
            secKillService.prepare(goodsId);

            loginAs(2);
            String orderNo = secKillService.secKill(goodsId);
            assertNotNull(orderNo, "第一次秒杀应该成功并返回订单号");
            System.out.println("第一次秒杀应该成功并返回订单号"+orderNo);

            loginAs(2);
            BusinessException e = assertThrows(BusinessException.class,
                    () -> secKillService.secKill(goodsId));
            assertTrue(e.getMessage().contains("已经参与"), "提示应是已经参与过");
            System.out.println("提示应是已经参与过");

            assertEquals(1, orderCount(goodsId), "第二次被拒，订单不增");
            System.out.println("第二次被拒，订单不增");
            assertEquals(2, goodsStatus(goodsId), "商品仍是已售出(2)");
            System.out.println("商品仍是已售出(2)");
        } finally {
            cleanUp(goodsId);
        }
    }

    @Test
    @DisplayName("秒杀已售完：已售出的商品不能再发起、不能再抢，订单不增")
    void soldOutGoodsCannotBeSeckilled() {
        long goodsId = insertGoods("秒杀-已售完", 2);   // 直接插成 status=2 已售出
        try {
            cleanRedis(goodsId);

            loginAs(1);
            BusinessException prepareErr = assertThrows(BusinessException.class,
                    () -> secKillService.prepare(goodsId));
            assertTrue(prepareErr.getMessage().contains("不在售"), "已售出商品不能发起秒杀");

            loginAs(2);
            BusinessException seckillErr = assertThrows(BusinessException.class,
                    () -> secKillService.secKill(goodsId));
            assertTrue(seckillErr.getMessage().contains("抢光"), "抢已售完的商品应提示被抢光");

            assertEquals(0, orderCount(goodsId), "被拒后不应产生订单");
            assertEquals(2, goodsStatus(goodsId), "商品状态仍是已售出(2)");
        } finally {
            cleanUp(goodsId);
        }
    }
}