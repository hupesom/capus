package com.example.trade.service.impl;

import com.example.trade.entity.Goods;
import com.example.trade.entity.PageBean;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.GoodsMapper;
import com.example.trade.service.GoodsService;
import com.example.trade.utils.ThreadLocalUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * @author hupesom
 * @create 2026-10-26 10:18
 */
@Service
@Slf4j
public class GoodsServiceImpl implements GoodsService {
    @Autowired
    private GoodsMapper goodsMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private ObjectMapper objectMapper;
    private static final String GOODS_DETAIL_KEY_PREFIX = "goods:detail:";
    //    private static final Logger log = LoggerFactory.getLogger(GoodsServiceImpl.class);
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1])" +
                    " else return 0 end", Long.class);
    //计数器
    private static final String VIEW_COUNT_KEY_PREFIX = "goods:view:";


    /**
     * 发布商品。
     * seller_id 和 create_user 都从 ThreadLocal 取 —— 卖家是谁由服务端决定，
     * 客户端传什么不算数（否则就能冒充别人卖东西）。
     */
    @Override
    public void add(Goods goods) {
        Integer userId = ThreadLocalUtil.getUserId();
        goods.setCreateUser(userId);
        goods.setSellerId(userId);
        goodsMapper.add(goods);
    }

    /**
     * 商品列表（买家视角）：不按 create_user 过滤，买家能看到所有人的商品。
     */
    @Override
    public PageBean<Goods> get(Integer pageNum, Integer pageSize, Integer categoryId, Integer status, String keyword) {
        PageBean<Goods> pageBean = new PageBean<>();
        PageHelper.startPage(pageNum, pageSize);
        List<Goods> goodsList = goodsMapper.get(categoryId, status, keyword);

        PageInfo<Goods> pageInfo = new PageInfo<>(goodsList);
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());
        return pageBean;
    }

    /**
     * 商品详情 + 浏览量自增。
     * 浏览量单独一个方法，是因为原来把两条 SQL 塞进一个 @Select 里，
     * 那叫多语句，JDBC 默认不允许（要额外开 allowMultiQueries）。
     */
    @Override
    public Goods detail(Long id) {
        String key = GOODS_DETAIL_KEY_PREFIX + id;
        Goods goods = null;

        String json = stringRedisTemplate.opsForValue().get(key);
        if (json != null) {
            if (json.isBlank()) {
                throw new BusinessException("商品不存在或者已下架");
            }
            try {
                Goods cached = objectMapper.readValue(json, Goods.class);
                Long viewCount = stringRedisTemplate.opsForValue().increment(VIEW_COUNT_KEY_PREFIX + id);
                cached.setViewCount(viewCount == null ? 0 : viewCount.intValue());
                return cached;
//                return objectMapper.readValue(json, Goods.class);
            } catch (JsonProcessingException e) {
                log.error("缓存反序列化失败,key:{}", key, e);
            }
        }

        //缓存未命中，开始强锁防击穿（大量查询一起在mysql执行）
        String lockKey = "lock:goods:detail:" + id;
        String lockValue = UUID.randomUUID().toString();
        //如果 Redis 里没有这个 Key，我就设置成功并返回 true；如果这个 Key 已经存在了，我就什么都不做返回 false。
        //为什么不用“先 get 判断，再 set”？ 因为那样不是原子操作！高并发下，10000个线程可能同时 get 到 null，
        // 然后都去 set 成功，锁就形同虚设。setIfAbsent 在 Redis 底层是单线程执行的，绝对安全。
        Boolean isLock = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, lockValue, 3, TimeUnit.SECONDS);
        //没抢到锁，说明别人正在查数据库，直接失败
        if (!Boolean.TRUE.equals(isLock)) {

            log.warn("当前商品{}正处于缓存重建中，请稍后再来", id);
            throw new BusinessException("系统繁忙，请稍后重试");
        }
        //抢到锁的人，去查mysql
        try {
            // 双重检查：防止你在抢锁的时候，别人已经把缓存建好了
            String doubleCheckJson = stringRedisTemplate.opsForValue().get(key);
            if (doubleCheckJson != null && !doubleCheckJson.isBlank()) {
                Goods cached = objectMapper.readValue(doubleCheckJson, Goods.class);
                // 👇 补上这行，拿最新 Redis 计数覆盖
                Long viewCount = stringRedisTemplate.opsForValue().increment(VIEW_COUNT_KEY_PREFIX + id);
                cached.setViewCount(viewCount == null ? 0 : viewCount.intValue());
                return cached;
            }

            // 查数据库
            goods = goodsMapper.detail(id);
            if (goods == null) {
                // 防穿透：缓存空值 60 秒
                stringRedisTemplate.opsForValue().set(key, "", 60, TimeUnit.SECONDS);
                throw new BusinessException("商品不存在或已下架");
            }

            // ⚠️ 核心细节：先自增浏览量，再写缓存！否则缓存里的是旧数据
//            goodsMapper.incrViewCount(id);
//            goods.setViewCount(goods.getViewCount() + 1);

            Long viewCount = stringRedisTemplate.opsForValue().increment(VIEW_COUNT_KEY_PREFIX + id);
            goods.setViewCount(viewCount == null ? 0 : viewCount.intValue());

            // 写入缓存（10分钟）
            long ttl = 10 + ThreadLocalRandom.current().nextInt(5);
            String goodsJson = objectMapper.writeValueAsString(goods);
            stringRedisTemplate.opsForValue().set(key, goodsJson, ttl, TimeUnit.MINUTES);

        } catch (Exception e) {
            log.error("查数据库或写缓存异常", e);
            // 如果是自己抛的 BusinessException，要原样抛出去
            if (e instanceof BusinessException) {
                throw (BusinessException) e;
            }
            throw new BusinessException("系统异常，请稍后再试");
        } finally {
            // ================= 4. 无论成败，必须释放锁 =================
            stringRedisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(lockKey), lockValue);
//            stringRedisTemplate.delete(lockKey);
        }

        return goods;
    }

    /**
     * 编辑商品：SQL 里带了 create_user 条件，只能改自己发布的。
     */
    @Override
    public void update(Goods goods) {
        Integer userId = ThreadLocalUtil.getUserId();
        goodsMapper.update(goods, userId);
        String key = GOODS_DETAIL_KEY_PREFIX + goods.getId().toString();
        stringRedisTemplate.delete(key);
    }

    /**
     * 上架 / 下架。
     * status 只允许 1（在售）或 3（下架）—— 2（已售出）是系统状态，不该手工设。
     */
    @Override
    public void status(Long id, Integer status) {
        if (status == null || (status != 1 && status != 3)) {
            throw new BusinessException("商品状态只能是 1(上架) 或 3(下架)");
        }
        Integer userId = ThreadLocalUtil.getUserId();
        goodsMapper.status(userId, id, status);
        String key = GOODS_DETAIL_KEY_PREFIX + id.toString();
        stringRedisTemplate.delete(key);

    }

    @Override
    public void delete(Long id) {
        Integer userId = ThreadLocalUtil.getUserId();
        goodsMapper.delete(id, userId);
        String key = GOODS_DETAIL_KEY_PREFIX + id.toString();
        stringRedisTemplate.delete(key);
        stringRedisTemplate.delete(VIEW_COUNT_KEY_PREFIX + id);
    }

    /**
     * 我发布的商品（卖家视角，含已售出/已下架）。
     */
    @Override
    public PageBean<Goods> mine(Integer pageNum, Integer pageSize) {
        Integer userId = ThreadLocalUtil.getUserId();
        PageBean<Goods> pageBean = new PageBean<>();
        PageHelper.startPage(pageNum, pageSize);
        List<Goods> list = goodsMapper.mine(userId);

        PageInfo<Goods> pageInfo = new PageInfo<>(list);
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());
        return pageBean;
    }
}
