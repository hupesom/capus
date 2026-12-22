package com.example.trade.service;

import com.example.trade.entity.PageBean;
import com.example.trade.entity.Review;
import com.example.trade.entity.ReviewSummary;

/** 买卖互评：订单完成后买卖双方各评一次，评价对象挂在 user.id 上 */
public interface ReviewService {

    /** 提交评价（role / 被评人 / 商品 id 全部由服务端按订单推导） */
    Review add(Review req);

    /** 某商品相关订单的评价列表 */
    PageBean<Review> goodsReviews(Long goodsId, Integer pageNum, Integer pageSize);

    /** 某用户收到的评价汇总（条数 + 平均分）+ 分页列表 */
    ReviewSummary userReviews(Integer userId, Integer pageNum, Integer pageSize);
}
