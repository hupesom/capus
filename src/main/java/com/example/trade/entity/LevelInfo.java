package com.example.trade.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 等级信息：等级由 points 实时换算，不单独存列（避免两处不一致）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LevelInfo {
    private Integer userId;
    private Integer points;
    private Integer level;
    private String levelName;
    /** 升到下一级所需积分，满级为 null */
    private Integer nextLevelPoints;
    /** 当前等级每天可发布商品数 */
    private Integer dailyPublishLimit;
    /** 今天已发布数量 */
    private Integer todayPublished;
}
