package com.example.trade.service;

import com.example.trade.entity.SignResult;
import com.example.trade.entity.SignSummary;

/**
 * 每日签到（Redis BitMap）。
 * 每个月一个 key：sign:<userId>:<yyyyMM>，第 day 天对应 offset = day - 1。
 * 一次 SETBIT 同时完成「判重 + 记录」；连续天数额外存 sign:streak:<userId> 的 hash。
 */
public interface SignService {

    /** 签到：今天已签抛 BusinessException("今天已经签到过了") */
    SignResult sign();

    /** 本月签到统计：已签天数（BITCOUNT）、连续天数、今天是否已签 */
    SignSummary summary();
}
