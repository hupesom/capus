package com.example.trade.service;

import com.example.trade.entity.LevelInfo;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.PointLog;

/**
 * 积分与等级底座。
 *
 * 规则（全部集中在这里，改规则只动这一个类）：
 *   等级阈值：Lv1 <100、Lv2 100-299、Lv3 300-699、Lv4 700-1499、Lv5 >=1500
 *   积分来源：签到 +1；连续签到每满 7 天额外 +5；订单完成买卖双方各 +10；
 *            取消订单的操作方 -2；收到 4-5 星评价 +5，收到 1-2 星 -3（每天最多计 3 条评价分）
 *   等级权益：每日发布上限 Lv1 3 件 / Lv2 5 件 / Lv3 8 件 / Lv4 12 件 / Lv5 20 件
 *
 * 所有加分/扣分只能走 addPoints 一条路：锁行读积分 → 写回 → 记流水，三步在同一个事务里。
 */
public interface LevelService {

    String REASON_SIGN = "sign";
    String REASON_SIGN_STREAK = "sign_streak";
    String REASON_ORDER_DONE = "order_done";
    String REASON_ORDER_CANCEL = "order_cancel";
    String REASON_REVIEW_GOOD = "review_good";
    String REASON_REVIEW_BAD = "review_bad";

    /** 按积分算等级（1-5） */
    int levelOf(Integer points);

    /** 等级名称（用作徽章展示） */
    String levelNameOf(int level);

    /** 该等级每日可发布商品数 */
    int dailyPublishLimitOf(int level);

    /**
     * 给用户加/扣积分并记流水。
     *
     * @return 实际生效的变化量（积分被扣到 0 就止住，所以可能小于请求的 delta；用户不存在返回 0）
     */
    int addPoints(Integer userId, int delta, String reason, Long refId);

    /** 查询用户当前等级信息（积分、等级、下一级门槛、今日已发布数） */
    LevelInfo info(Integer userId);

    /** 等级权益：每天发布上限校验，超了抛 BusinessException */
    void checkPublishQuota(Integer userId);

    /** 积分流水分页 */
    PageBean<PointLog> logs(Integer userId, Integer pageNum, Integer pageSize);
}
