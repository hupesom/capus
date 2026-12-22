package com.example.trade.entity;

import lombok.Data;

/** 某用户收到的评价汇总 + 分页列表 */
@Data
public class ReviewSummary {
    private Integer userId;
    /** 收到的评价总数 */
    private Integer count;
    /** 平均分（保留两位小数），没有评价时为 0 */
    private Double avgRating;
    private PageBean<Review> page;
}
