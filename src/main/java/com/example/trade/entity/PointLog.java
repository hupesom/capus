package com.example.trade.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分流水：每一次积分变动记一条，用来对账。
 * delta 正数为加，负数为扣；ref_id 存关联的业务 id（订单 id / 评价 id，签到为 null）。
 */
@Data
public class PointLog {
    private Long id;
    private Integer userId;
    private Integer delta;
    /** sign / sign_streak / order_done / order_cancel / review_good / review_bad */
    private String reason;
    private Long refId;
    private LocalDateTime createTime;
}
