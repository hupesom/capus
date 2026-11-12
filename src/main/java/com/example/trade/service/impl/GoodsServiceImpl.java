package com.example.trade.service.impl;

import com.example.trade.entity.Goods;
import com.example.trade.entity.PageBean;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.GoodsMapper;
import com.example.trade.service.GoodsService;
import com.example.trade.utils.RedisKeys;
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

    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1])" +
                    " else return 0 end", Long.class);

    private void evictDetailCache(Long id) {
        try {
            stringRedisTemplate.delete(RedisKeys.GOODS_DETAIL + id);
        } catch (Exception e) {
            log.error("删除商品详情缓存失败，id={}", id, e);
        }
    }

    /** 浏览量只累加 Redis，并把商品标记为「待刷回」，由 ViewCountSyncTask 写 MySQL */
    private void incrView(Long id, Goods goods) {
        try {
            Long viewCount = stringRedisTemplate.opsForValue().increment(RedisKeys.GOODS_VIEW + id);
            stringRedisTemplate.opsForSet().add(RedisKeys.GOODS_VIEW_DIRTY, String.valueOf(id));
            goods.setViewCount(viewCount == null ? 0 : viewCount.intValue());
        } catch (Exception e) {
            // 计数失败不影响详情本身返回
            log.error("浏览量计数失败, id={}", id, e);
        }
    }

    @Override
    public void add(Goods goods) {
        Integer userId = ThreadLocalUtil.getUserId();
        goods.setCreateUser(userId);
        goods.setSellerId(userId);
        goodsMapper.add(goods);
    }

    @Override
    public PageBean<Goods> get(Integer pageNum, Integer pageSize, Integer categoryId, Integer status, String keyword) {
        int p = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int s = (pageSize == null || pageSize < 1) ? 10 : Math.min(pageSize, 50);
        PageHelper.startPage(p, s);
        List<Goods> goodsList = goodsMapper.get(categoryId, status, keyword);

        PageBean<Goods> pageBean = new PageBean<>();
        PageInfo<Goods> pageInfo = new PageInfo<>(goodsList);
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());
        return pageBean;
    }

    @Override
    public Goods detail(Long id) {
        String key = RedisKeys.GOODS_DETAIL + id;

        String json = stringRedisTemplate.opsForValue().get(key);
        if (json != null) {
            if (json.isBlank()) {
                throw new BusinessException("商品不存在或者已下架");
            }
            try {
                Goods cached = objectMapper.readValue(json, Goods.class);
                incrView(id, cached);
                return cached;
            } catch (JsonProcessingException e) {
                log.error("缓存反序列化失败,key:{}", key, e);
            }
        }

        // 防击穿：抢不到锁时短重试 + 复查缓存，而不是立刻把用户打回「系统繁忙」
        String lockKey = RedisKeys.LOCK_GOODS_DETAIL + id;
        String lockValue = UUID.randomUUID().toString();
        Boolean isLock = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            isLock = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, lockValue, 3, TimeUnit.SECONDS);
            if (Boolean.TRUE.equals(isLock)) {
                break;
            }
            String ready = stringRedisTemplate.opsForValue().get(key);
            if (ready != null) {
                if (ready.isBlank()) {
                    throw new BusinessException("商品不存在或者已下架");
                }
                try {
                    Goods cached = objectMapper.readValue(ready, Goods.class);
                    incrView(id, cached);
                    return cached;
                } catch (JsonProcessingException ignored) {
                    // 缓存内容异常，继续等锁重建
                }
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (!Boolean.TRUE.equals(isLock)) {
            log.warn("商品{}详情缓存重建中，重试后仍未拿到锁", id);
            throw new BusinessException("系统繁忙，请稍后重试");
        }

        try {
            // 双重检查：抢锁期间别人可能已经把缓存建好
            String doubleCheckJson = stringRedisTemplate.opsForValue().get(key);
            if (doubleCheckJson != null && !doubleCheckJson.isBlank()) {
                Goods cached = objectMapper.readValue(doubleCheckJson, Goods.class);
                incrView(id, cached);
                return cached;
            }

            Goods goods = goodsMapper.detail(id);
            if (goods == null) {
                // 防穿透：空值缓存 60 秒
                stringRedisTemplate.opsForValue().set(key, "", 60, TimeUnit.SECONDS);
                throw new BusinessException("商品不存在或已下架");
            }
            incrView(id, goods);
            long ttl = 10 + ThreadLocalRandom.current().nextInt(5);
            stringRedisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(goods), ttl, TimeUnit.MINUTES);
            return goods;
        } catch (Exception e) {
            log.error("查数据库或写缓存异常, id={}", id, e);
            if (e instanceof BusinessException) {
                throw (BusinessException) e;
            }
            throw new BusinessException("系统异常，请稍后再试");
        } finally {
            try {
                stringRedisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(lockKey), lockValue);
            } catch (Exception e) {
                // 解锁失败不能覆盖正常返回（锁本身 3 秒后自动过期）
                log.error("释放商品详情锁失败, key={}", lockKey, e);
            }
        }
    }

    @Override
    public void update(Goods goods) {
        int rows = goodsMapper.update(goods, ThreadLocalUtil.getUserId());
        if (rows == 0) {
            throw new BusinessException("商品不存在或无权修改");
        }
        evictDetailCache(goods.getId());
    }

    @Override
    public void status(Long id, Integer status) {
        if (status == null || (status != 1 && status != 3)) {
            throw new BusinessException("商品状态只能是 1(上架) 或 3(下架)");
        }
        int rows = goodsMapper.status(ThreadLocalUtil.getUserId(), id, status);
        if (rows == 0) {
            throw new BusinessException("商品不存在或无权修改");
        }
        evictDetailCache(id);
    }

    @Override
    public void delete(Long id) {
        int rows = goodsMapper.delete(id, ThreadLocalUtil.getUserId());
        if (rows == 0) {
            throw new BusinessException("商品不存在或无权删除");
        }
        try {
            stringRedisTemplate.delete(RedisKeys.GOODS_DETAIL + id);
            stringRedisTemplate.delete(RedisKeys.GOODS_VIEW + id);
            stringRedisTemplate.opsForSet().remove(RedisKeys.GOODS_VIEW_DIRTY, String.valueOf(id));
        } catch (Exception e) {
            log.error("删除商品缓存失败, id={}", id, e);
        }
    }

    @Override
    public PageBean<Goods> mine(Integer pageNum, Integer pageSize) {
        int p = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int s = (pageSize == null || pageSize < 1) ? 10 : Math.min(pageSize, 50);
        PageHelper.startPage(p, s);
        List<Goods> list = goodsMapper.mine(ThreadLocalUtil.getUserId());

        PageBean<Goods> pageBean = new PageBean<>();
        PageInfo<Goods> pageInfo = new PageInfo<>(list);
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());
        return pageBean;
    }
}
