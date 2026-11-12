package com.example.trade;

import com.example.trade.service.SecKillService;
import com.example.trade.utils.RedisKeys;
import com.example.trade.utils.ThreadLocalUtil;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 秒杀并发压测。
 *
 * ⚠️ 会连真实 MySQL 下真实订单，默认禁用，需要手工准备「用户 1 名下、在售、id=113」的商品，
 *    去掉 @Disabled 后单独运行。常规 mvn test 不该跑这个。
 */
@SpringBootTest
@Disabled("压测会写真实订单，需手工准备数据后单独运行")
public class SecKillStressTest {

    @Autowired
    private SecKillService secKillService;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    public void stress() throws Exception {
        Long goodsId = 113L;
        int threads = 50;
        int perThread = 20;
        int total = threads * perThread;

        stringRedisTemplate.delete(RedisKeys.SECKILL_STOCK + goodsId);
        stringRedisTemplate.delete(RedisKeys.SECKILL_BUYERS + goodsId);
        // prepare 要校验商品归属，先模拟卖家身份
        Map<String, Object> seller = new HashMap<>();
        seller.put("id", 1);
        ThreadLocalUtil.set(seller);
        try {
            secKillService.prepare(goodsId);
        } finally {
            ThreadLocalUtil.remove();
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();
        AtomicInteger uidgen = new AtomicInteger(6);

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    go.await();
                    for (int j = 0; j < perThread; j++) {
                        Map<String, Object> login = new HashMap<>();
                        login.put("id", uidgen.getAndIncrement());
                        ThreadLocalUtil.set(login);
                        try {
                            secKillService.secKill(goodsId);
                            success.incrementAndGet();
                        } catch (Exception e) {
                            fail.incrementAndGet();
                        } finally {
                            ThreadLocalUtil.remove();
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await();
        long start = System.currentTimeMillis();
        go.countDown();
        done.await(60, TimeUnit.SECONDS);
        long cost = System.currentTimeMillis() - start;
        pool.shutdown();

        System.out.println("================ 秒杀压测结果 ================");
        System.out.println("并发请求数   = " + total);
        System.out.println("成功下单数   = " + success.get());
        System.out.println("失败数       = " + fail.get());
        System.out.println("耗时(ms)     = " + cost);
        System.out.println("QPS(约)      = " + (total * 1000L / Math.max(cost, 1)));
        System.out.println("================================================");
    }
}
