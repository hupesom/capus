package com.example.trade.entity;

/** GEOSEARCH 命中的一条：商品 id + 距离（公里） */
public record GeoHit(Long id, double distanceKm) {
}
