package com.example.trade.service;

import com.example.trade.entity.GeoHit;
import com.example.trade.entity.Goods;

import java.util.List;

/**
 * 商品坐标（Redis GEO，底层是 ZSet）。
 * 写入时机：发布在售、编辑后仍在售、取消订单回到在售、应用启动预热；
 * 移除时机：下架、售出、删除。
 */
public interface GeoService {

    /** 把有坐标的商品写入 geo:goods（覆盖旧位置） */
    void add(Goods goods);

    /** 从 geo:goods 移除（下架/售出/删除） */
    void remove(Long goodsId);

    /** 按半径查附近商品 id + 距离（公里），按距离升序最多返回 limit 条 */
    List<GeoHit> search(double lng, double lat, double radiusKm, int limit);
}
