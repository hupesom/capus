package com.example.trade.service.impl;

import com.example.trade.entity.Orders;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.Review;
import com.example.trade.entity.ReviewSummary;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.OrdersMapper;
import com.example.trade.mapper.PointLogMapper;
import com.example.trade.mapper.ReviewMapper;
import com.example.trade.service.LevelService;
import com.example.trade.service.ReviewService;
import com.example.trade.utils.ThreadLocalUtil;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ReviewServiceImpl implements ReviewService {

    /** 每单每方只能评一次；同一被评人每天最多计 3 条评价分，防刷 */
    private static final int MAX_REVIEW_POINT_PER_DAY = 3;

    @Autowired
    private ReviewMapper reviewMapper;
    @Autowired
    private OrdersMapper ordersMapper;
    @Autowired
    private PointLogMapper pointLogMapper;
    @Autowired
    private LevelService levelService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Review add(Review req) {
        Integer reviewerId = ThreadLocalUtil.getUserId();
        if (req == null || req.getOrderId() == null) {
            throw new BusinessException("订单id不能为空");
        }
        if (req.getRating() == null || req.getRating() < 1 || req.getRating() > 5) {
            throw new BusinessException("评分必须是 1-5 星");
        }
        Orders order = ordersMapper.detail(req.getOrderId());
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (order.getStatus() == null || order.getStatus() != 2) {
            throw new BusinessException("订单完成后才能评价");
        }
        boolean buyer = order.getBuyerId() != null && order.getBuyerId().equals(reviewerId);
        boolean seller = order.getSellerId() != null && order.getSellerId().equals(reviewerId);
        if (!buyer && !seller) {
            throw new BusinessException("无权评价该订单");
        }
        if (reviewMapper.findByOrderAndReviewer(order.getId(), reviewerId) != null) {
            throw new BusinessException("已经评价过该订单了");
        }

        Review review = new Review();
        review.setOrderId(order.getId());
        review.setGoodsId(order.getGoodsId());
        review.setReviewerId(reviewerId);
        review.setRevieweeId(buyer ? order.getSellerId() : order.getBuyerId());
        // 1 买家评卖家，2 卖家评买家
        review.setRole(buyer ? 1 : 2);
        review.setRating(req.getRating());
        review.setContent(req.getContent() == null ? "" : req.getContent().trim());
        try {
            reviewMapper.add(review);
        } catch (DuplicateKeyException e) {
            // 并发提交同一订单同一评价人时，唯一键 uk_order_reviewer 兜底
            throw new BusinessException("已经评价过该订单了");
        }

        // 与积分底座联动：4-5 星 +5，1-2 星 -3，3 星不计分；被评人每天最多计 3 条
        int delta = 0;
        String reason = null;
        if (review.getRating() >= 4) {
            delta = 5;
            reason = LevelService.REASON_REVIEW_GOOD;
        } else if (review.getRating() <= 2) {
            delta = -3;
            reason = LevelService.REASON_REVIEW_BAD;
        }
        if (delta != 0
                && pointLogMapper.countTodayReviewPoints(review.getRevieweeId()) < MAX_REVIEW_POINT_PER_DAY) {
            levelService.addPoints(review.getRevieweeId(), delta, reason, review.getId());
        }
        return review;
    }

    @Override
    public PageBean<Review> goodsReviews(Long goodsId, Integer pageNum, Integer pageSize) {
        if (goodsId == null) {
            throw new BusinessException("商品id不能为空");
        }
        int p = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int s = (pageSize == null || pageSize < 1) ? 10 : Math.min(pageSize, 50);
        PageHelper.startPage(p, s);
        List<Review> list = reviewMapper.listByGoods(goodsId);
        PageBean<Review> pageBean = new PageBean<>();
        PageInfo<Review> pageInfo = new PageInfo<>(list);
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());
        return pageBean;
    }

    @Override
    public ReviewSummary userReviews(Integer userId, Integer pageNum, Integer pageSize) {
        if (userId == null) {
            throw new BusinessException("用户id不能为空");
        }
        int p = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int s = (pageSize == null || pageSize < 1) ? 10 : Math.min(pageSize, 50);

        int count = reviewMapper.countByReviewee(userId);
        Double avg = reviewMapper.avgRatingOfReviewee(userId);

        PageHelper.startPage(p, s);
        List<Review> list = reviewMapper.listByReviewee(userId);
        PageInfo<Review> pageInfo = new PageInfo<>(list);
        PageBean<Review> pageBean = new PageBean<>();
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());

        ReviewSummary summary = new ReviewSummary();
        summary.setUserId(userId);
        summary.setCount(count);
        summary.setAvgRating(avg == null ? 0.0 : Math.round(avg * 100.0) / 100.0);
        summary.setPage(pageBean);
        return summary;
    }
}
