package com.example.trade.service.impl;

import com.example.trade.entity.GeoHit;
import com.example.trade.entity.Goods;
import com.example.trade.entity.NearbyGoods;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.PickupSpot;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.GoodsMapper;
import com.example.trade.service.GeoService;
import com.example.trade.service.GoodsService;
import com.example.trade.service.LevelService;
import com.example.trade.service.PickupSpotService;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    @Autowired
    private LevelService levelService;
    @Autowired
    private GeoService geoService;
    @Autowired
    private PickupSpotService pickupSpotService;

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

    /**
     * 浏览量只累加 Redis，并把商品标记为「待刷回」，由 ViewCountSyncTask 写 MySQL。
     * 这里不改商品对象上的 viewCount：页面展示值在 detail() 里按「DB 值 + Redis 未落库增量」合成，
     * 否则刷库把 key 扣回 0 后，展示值会从 1 重新累计。
     */
    private void incrView(Long id) {
        try {
            stringRedisTemplate.opsForValue().increment(RedisKeys.GOODS_VIEW + id);
            stringRedisTemplate.opsForSet().add(RedisKeys.GOODS_VIEW_DIRTY, String.valueOf(id));
        } catch (Exception e) {
            // 计数失败不影响详情本身返回
            log.error("浏览量计数失败, id={}", id, e);
        }
        // UV：用 HyperLogLog 按 userId 去重，和上面的 PV 计数在同一处增长。
        // 游客没有 userId（免登录也能看详情），不参与 UV，口径就是「登录用户去重数」。
        try {
            Map<String, Object> user = ThreadLocalUtil.get();
            Object uid = user == null ? null : user.get("id");
            if (uid != null) {
                stringRedisTemplate.opsForHyperLogLog()
                        .add(RedisKeys.GOODS_UV + id, String.valueOf(uid));
            }
        } catch (Exception e) {
            log.error("浏览 UV 记录失败, id={}", id, e);
        }
    }

    /**
     * 面交点名称 → 经纬度。
     * 约定：pickupSpot == null 表示「不传/不改」，空串表示「清空面交点」，其它按字典换算。
     */
    private void applyPickupSpot(Goods goods) {
        String spotName = goods.getPickupSpot();
        if (spotName == null) {
            return;
        }
        if (spotName.isBlank()) {
            goods.setPickupSpot("");
            goods.setLongitude(null);
            goods.setLatitude(null);
            return;
        }
        PickupSpot spot = pickupSpotService.requireByName(spotName.trim());
        goods.setPickupSpot(spot.getName());
        goods.setLongitude(spot.getLongitude());
        goods.setLatitude(spot.getLatitude());
    }

    @Override
    public void add(Goods goods) {
        Integer userId = ThreadLocalUtil.getUserId();
        // 等级权益：每日发布上限（等级越高上限越大）
        levelService.checkPublishQuota(userId);
        // 坐标只认面交点字典：先把客户端请求体里可能自带的经纬度清掉，
        // 防止不传 pickupSpot、自己填 longitude/latitude 就把坐标写进库（绕过字典）。
        // 清掉之后，只有 pickupSpot 命中字典，applyPickupSpot 才会写入服务端算出的坐标。
        goods.setLongitude(null);
        goods.setLatitude(null);
        // 面交点：不在字典里直接拒；空串当没填
        if (goods.getPickupSpot() != null && goods.getPickupSpot().isBlank()) {
            goods.setPickupSpot(null);
        } else {
            applyPickupSpot(goods);
        }
        goods.setCreateUser(userId);
        goods.setSellerId(userId);
        goodsMapper.add(goods);
        // 新发布固定 status=1 在售，有坐标就进 GEO
        geoService.add(goods);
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
        Goods goods;
        try {
            goods = detailWithCache(id);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("商品详情缓存链路异常，降级查数据库，id={}", id, e);
            goods = loadDetailFromDb(id);
        }
        goods.setUvCount(readUv(id));
        goods.setViewCount(readViewCount(id, goods.getViewCount()));
        return goods;
    }

    /**
     * 展示用的浏览量 = 详情对象里的 DB 值（可能是缓存里写入时的值）+ Redis 里尚未落库的增量。
     * 读 Redis 失败就只返回 DB 值，不影响详情本身。
     */
    private int readViewCount(Long id, Integer dbViewCount) {
        int base = dbViewCount == null ? 0 : dbViewCount;
        try {
            String delta = stringRedisTemplate.opsForValue().get(RedisKeys.GOODS_VIEW + id);
            if (delta != null) {
                base += Integer.parseInt(delta);
            }
        } catch (Exception e) {
            log.warn("读取浏览量增量失败, id={}", id, e);
        }
        return base;
    }

    /** 读 HyperLogLog 估算的去重浏览人数；读失败返回 null 让接口降级但不报错 */
    private Long readUv(Long id) {
        try {
            Long uv = stringRedisTemplate.opsForHyperLogLog().size(RedisKeys.GOODS_UV + id);
            return uv == null ? 0L : uv;
        } catch (Exception e) {
            log.warn("读取商品 UV 失败, id={}", id, e);
            return null;
        }
    }

    private Goods loadDetailFromDb(Long id) {
        Goods good = goodsMapper.detail(id);
        if (good == null) {
            throw new BusinessException("商品不存在活着已下架");
        }
        incrView(id);
        return good;
    }

    private Goods detailWithCache(Long id) {
        String key = RedisKeys.GOODS_DETAIL + id;
        String json = stringRedisTemplate.opsForValue().get(key);
        if (json != null) {
            if (json.isBlank()) {
                throw new BusinessException("商品不存在或者已下架");
            }
            try {
                Goods cache = objectMapper.readValue(json, Goods.class);
                incrView(id);
                return cache;
            } catch (JsonProcessingException e) {
                log.error("缓存反序列化失败，key={}", key, e);
            }
        }

        String lockKey = RedisKeys.LOCK_GOODS_DETAIL + id;
        String lockValue = UUID.randomUUID().toString();
        Boolean isLock = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            isLock = stringRedisTemplate.opsForValue()
                    .setIfAbsent(lockKey, lockValue, 3, TimeUnit.SECONDS);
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
                    incrView(id);
                    return cached;

                } catch (JsonProcessingException ignored) {

                }
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        //一直没等到 自己去查库
        if (!Boolean.TRUE.equals(isLock)) {
            log.warn("商品{}详情缓存重建中，降级查数据库", id);
            return loadDetailFromDb(id);
        }

        //查库
        try {
            //先看看现在缓存里有没有
            String doubleCheckJson = stringRedisTemplate.opsForValue().get(key);
            if (doubleCheckJson != null && !doubleCheckJson.isBlank()) {
                try {

                    Goods cached = objectMapper.readValue(doubleCheckJson, Goods.class);
                    incrView(id);
                    return cached;
                }catch (JsonProcessingException e){

                }
            }

            //缓存没有，开始查库
            Goods goods = goodsMapper.detail(id);
            if (goods == null) {
                //防穿透
                stringRedisTemplate.opsForValue().set(
                        key, "", 60, TimeUnit.SECONDS
                );
                throw new BusinessException("商品不存在或者已下架");
            }

            incrView(id);

            //写缓存防止雪崩
            long ttl = 10 + ThreadLocalRandom.current().nextInt(5);
            try {
                String goodsJson = objectMapper.writeValueAsString(goods);
                stringRedisTemplate.opsForValue()
                        .set(key, goodsJson, ttl, TimeUnit.SECONDS);
            } catch (Exception e) {
                log.warn("写商品详情缓存失败,id={}", id, e);
            }
            return goods;
        } finally {
            try {
                stringRedisTemplate.execute(UNLOCK_SCRIPT,
                        Collections.singletonList(lockKey),
                        lockValue);
            } catch (Exception e) {
                log.error("释放商品详情缓存失败，key={}", lockKey,
                        e);
            }
        }
    }

    @Override
    public void update(Goods goods) {
        applyPickupSpot(goods);
        int rows = goodsMapper.update(goods, ThreadLocalUtil.getUserId());
        if (rows == 0) {
            throw new BusinessException("商品不存在或无权修改");
        }
        evictDetailCache(goods.getId());
        // 编辑可能换了面交点：以库里最新状态为准同步 GEO（在售且有坐标才留在 GEO）
        Goods latest = goodsMapper.detail(goods.getId());
        if (latest != null && latest.getStatus() != null && latest.getStatus() == 1
                && latest.getLongitude() != null && latest.getLatitude() != null) {
            geoService.add(latest);
        } else {
            geoService.remove(goods.getId());
        }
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
        // 下架要从 GEO 摘掉（附近查不到）；重新上架且有坐标就写回 GEO
        if (status == 1) {
            Goods latest = goodsMapper.detail(id);
            if (latest != null && latest.getLongitude() != null && latest.getLatitude() != null) {
                geoService.add(latest);
            }
        } else {
            geoService.remove(id);
        }
    }

    @Override
    public void delete(Long id) {
        int rows = goodsMapper.delete(id, ThreadLocalUtil.getUserId());
        if (rows == 0) {
            throw new BusinessException("商品不存在或无权删除");
        }
        geoService.remove(id);
        try {
            stringRedisTemplate.delete(RedisKeys.GOODS_DETAIL + id);
            stringRedisTemplate.delete(RedisKeys.GOODS_VIEW + id);
            stringRedisTemplate.delete(RedisKeys.GOODS_UV + id);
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

    @Override
    public PageBean<NearbyGoods> nearby(Double lng, Double lat, Double radiusKm, Integer categoryId,
                                        String spot, Integer pageNum, Integer pageSize) {
        double centerLng;
        double centerLat;
        if (spot != null && !spot.isBlank()) {
            PickupSpot ps = pickupSpotService.requireByName(spot.trim());
            centerLng = ps.getLongitude().doubleValue();
            centerLat = ps.getLatitude().doubleValue();
        } else if (lng != null && lat != null) {
            centerLng = lng;
            centerLat = lat;
        } else {
            throw new BusinessException("请提供经纬度 lng/lat，或面交点名称 spot");
        }
        double radius = radiusKm == null ? 2.0 : radiusKm;
        if (radius <= 0 || radius > 50) {
            throw new BusinessException("搜索半径需在 0-50 公里之间");
        }
        int p = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int s = (pageSize == null || pageSize < 1) ? 10 : Math.min(pageSize, 50);

        // GEOSEARCH 返回按距离升序的候选（最多 200 条），后面的过滤在内存做
        List<GeoHit> hits = geoService.search(centerLng, centerLat, radius, 200);
        PageBean<NearbyGoods> pageBean = new PageBean<>();
        if (hits.isEmpty()) {
            pageBean.setTotal(0);
            pageBean.setItems(List.of());
            return pageBean;
        }

        List<Long> ids = hits.stream().map(GeoHit::id).toList();
        Map<Long, Goods> map = new HashMap<>();
        List<Goods> goodsList = goodsMapper.selectByIds(ids);
        if (goodsList != null) {
            for (Goods g : goodsList) {
                map.put(g.getId(), g);
            }
        }

        List<NearbyGoods> all = new ArrayList<>();
        for (GeoHit hit : hits) {
            Goods g = map.get(hit.id());
            // GEO 里的 id 可能已被下架/删除：以数据库状态为准，只返回在售
            if (g == null || g.getStatus() == null || g.getStatus() != 1) {
                continue;
            }
            if (categoryId != null
                    && (g.getCategoryId() == null || g.getCategoryId().longValue() != categoryId.longValue())) {
                continue;
            }
            NearbyGoods n = new NearbyGoods();
            n.setId(g.getId());
            n.setTitle(g.getTitle());
            n.setPrice(g.getPrice());
            n.setCoverImg(g.getCoverImg());
            n.setCategoryId(g.getCategoryId());
            n.setPickupSpot(g.getPickupSpot());
            n.setSellerId(g.getSellerId());
            n.setDistanceKm(hit.distanceKm());
            all.add(n);
        }

        pageBean.setTotal(all.size());
        int from = (p - 1) * s;
        if (from >= all.size()) {
            pageBean.setItems(List.of());
        } else {
            pageBean.setItems(all.subList(from, Math.min(from + s, all.size())));
        }
        return pageBean;
    }
}
