package com.example.trade.service.impl;

import com.example.trade.entity.Goods;
import com.example.trade.entity.Orders;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.GoodsMapper;
import com.example.trade.service.OrdersService;
import com.example.trade.service.SecKillService;
import com.example.trade.utils.RedisKeys;
import com.example.trade.utils.ThreadLocalUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * 秒杀：Lua 原子扣库存 + 防重复参与，成功后复用普通下单链路。
 * <p>
 * 关键约束：校园二手商品是单件的，库存恒为 1。
 * 下单走 ordersService.add，内部用 goods.status=1 乐观锁把商品置为「已售出」，
 * 所以 Redis 库存必须和这一件商品一致；设成多库存会让后续请求全部下单失败并反复回滚。
 */
@Service
@Slf4j
public class SecKillServiceImpl implements SecKillService {

    private static final long ACTIVITY_MINUTES = 30;
    private static final long ACTIVITY_SECONDS = ACTIVITY_MINUTES * 60;

    private static final String SECKILL_LUA =
            "local stock = tonumber(redis.call('get',KEYS[1]) or '-1')\n" +
                    "if stock < 0 then return -1 end\n" +
                    "if redis.call('sismember',KEYS[2],ARGV[1]) == 1 then return 0 end\n" +
                    "if stock <= 0 then return -1 end\n" +
                    "redis.call('decr',KEYS[1])\n" +
                    "redis.call('sadd',KEYS[2],ARGV[1])\n" +
                    "redis.call('expire',KEYS[2],ARGV[2])\n" +
                    "return 1\n";

    private static final RedisScript<Long> SECKILL_SCRIPT = RedisScript.of(SECKILL_LUA, Long.class);

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private OrdersService ordersService;
    @Autowired
    private GoodsMapper goodsMapper;

    //商家发起秒杀
    @Override
    public void prepare(Long goodsId) {
        if (goodsId == null) {
            throw new BusinessException("请指定商品");
        }
        Integer userId = ThreadLocalUtil.getUserId();
        Goods goods = goodsMapper.detail(goodsId);
        if (goods == null) {
            throw new BusinessException("商品不存在");
        }
        if (goods.getStatus() == null || goods.getStatus() != 1) {
            throw new BusinessException("商品不在售，不能发起秒杀");
        }
        if (goods.getCreateUser() == null || !goods.getCreateUser().equals(userId)) {
            throw new BusinessException("只能为自己的商品发起秒杀");
        }

        // 用 set 而不是 setIfAbsent：重复调用要能真正重置活动
        stringRedisTemplate.opsForValue().set(RedisKeys.SECKILL_STOCK + goodsId, "1",
                ACTIVITY_MINUTES, TimeUnit.MINUTES);
        // 新一轮活动清空参与名单；名单的 TTL 由 Lua 在首次 sadd 时设置，
        // 和库存 key 同为 30 分钟，不会残留成「永久黑名单」
        stringRedisTemplate.delete(RedisKeys.SECKILL_BUYERS + goodsId);
    }

    //用户端秒杀
    @Override
    public String secKill(Long goodsId) {
        if (goodsId == null) {
            throw new BusinessException("请指定商品");
        }
        Integer userId = ThreadLocalUtil.getUserId();
        String stockKey = RedisKeys.SECKILL_STOCK + goodsId;
        String buyersKey = RedisKeys.SECKILL_BUYERS + goodsId;

        Long result = stringRedisTemplate.execute(SECKILL_SCRIPT,
                Arrays.asList(stockKey, buyersKey),
                String.valueOf(userId), String.valueOf(ACTIVITY_SECONDS));
        if (result == null) {
            throw new BusinessException("秒杀失败，请稍后重试");
        }
        if (result == -1L) {
            throw new BusinessException("手慢了，商品已被抢光");
        }
        if (result == 0L) {
            throw new BusinessException("已经参与过这次秒杀了");
        }

        try {
            Orders orders = new Orders();
            orders.setGoodsId(goodsId);
            ordersService.add(orders);
            return orders.getOrderNo();
        } catch (Exception e) {
            // 下单失败要把名额还回去，否则库存被白白扣掉
            try {
                stringRedisTemplate.opsForValue().increment(stockKey);
                stringRedisTemplate.opsForSet().remove(buyersKey, String.valueOf(userId));
            } catch (Exception rollbackError) {
                log.error("秒杀库存补偿失败, goodsId={}", goodsId, rollbackError);
            }
            throw e;
        }
    }
}
