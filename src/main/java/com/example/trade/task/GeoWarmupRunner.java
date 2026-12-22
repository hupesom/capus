package com.example.trade.task;

import com.example.trade.entity.Goods;
import com.example.trade.mapper.GoodsMapper;
import com.example.trade.service.GeoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动时按数据库里的面交点坐标预热 Redis GEO（geo:goods）。
 * 原因：GEO 数据在 Redis 里，Redis 重启/清空后附近查询会查不到东西；
 * 启动时扫一遍有坐标的商品：在售的写入 GEO，非在售的从 GEO 摘掉。
 */
@Component
@Slf4j
public class GeoWarmupRunner implements ApplicationRunner {

    @Autowired
    private GoodsMapper goodsMapper;
    @Autowired
    private GeoService geoService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<Goods> list = goodsMapper.listGeoGoods();
            int added = 0;
            int removed = 0;
            for (Goods g : list) {
                if (g.getStatus() != null && g.getStatus() == 1) {
                    geoService.add(g);
                    added++;
                } else {
                    geoService.remove(g.getId());
                    removed++;
                }
            }
            log.info("GEO 预热完成：写入 {} 件在售商品，清理 {} 件非在售商品", added, removed);
        } catch (Exception e) {
            // 预热失败不阻止启动，发布/编辑时会再写
            log.error("GEO 预热失败", e);
        }
    }
}
