package com.example.trade.entity;

import lombok.Data;

import java.math.BigDecimal;

/** 附近闲置商品返回项 */
@Data
public class NearbyGoods {
    private Long id;
    private String title;
    private BigDecimal price;
    private String coverImg;
    private Long categoryId;
    private String pickupSpot;
    private Integer sellerId;
    /** 距离（公里），由 Redis GEOSEARCH WITHDIST 换算 */
    private Double distanceKm;
}
