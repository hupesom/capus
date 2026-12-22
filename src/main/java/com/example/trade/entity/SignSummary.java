package com.example.trade.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 签到统计 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SignSummary {
    /** 当前月份 yyyy-MM */
    private String month;
    /** 本月已签到天数（BITCOUNT） */
    private Integer monthSignDays;
    /** 当前连续签到天数（断签则为 0） */
    private Integer streak;
    /** 今天是否已签 */
    private Boolean signedToday;
}
