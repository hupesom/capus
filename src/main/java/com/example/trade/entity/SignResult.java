package com.example.trade.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 签到结果 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SignResult {
    private Boolean signedToday;
    /** 本次签到实际到手的积分（含连签 7 天奖励） */
    private Integer pointsGained;
    /** 当前连续签到天数 */
    private Integer streak;
    /** 本月已签到天数 */
    private Integer monthSignDays;
}
