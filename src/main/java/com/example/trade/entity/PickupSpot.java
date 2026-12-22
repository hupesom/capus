package com.example.trade.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 校园面交点字典：不接地图逆地理编码，发布商品时从这里选一个点，
 * 后端按 dict 里的经纬度写进 goods.longitude / latitude 并同步 Redis GEO。
 */
@Data
public class PickupSpot {
    private Long id;
    private String name;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private LocalDateTime createTime;
}
