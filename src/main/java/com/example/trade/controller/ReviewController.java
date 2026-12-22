package com.example.trade.controller;

import com.example.trade.entity.PageBean;
import com.example.trade.entity.Result;
import com.example.trade.entity.Review;
import com.example.trade.entity.ReviewSummary;
import com.example.trade.service.ReviewService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 买卖互评接口。
 * 提交要登录；查商品评价、查用户收到的评价是公开读接口（游客也能看）。
 */
@Validated
@RestController
@RequestMapping("review")
public class ReviewController {

    @Autowired
    private ReviewService reviewService;

    /** 提交评价：body {orderId, rating(1-5), content}，角色和被评人由服务端按订单推导 */
    @PostMapping
    public Result<Review> add(@Valid @RequestBody Review review) {
        return Result.success(reviewService.add(review));
    }

    /** 某商品收到的评价列表 */
    @GetMapping("goods")
    public Result<PageBean<Review>> goods(
            @NotNull(message = "商品id不能为空") Long id,
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) Integer pageSize) {
        return Result.success(reviewService.goodsReviews(id, pageNum, pageSize));
    }

    /** 某用户收到的评价汇总（条数、平均分）与列表 */
    @GetMapping("user")
    public Result<ReviewSummary> user(
            @NotNull(message = "用户id不能为空") Integer id,
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) Integer pageSize) {
        return Result.success(reviewService.userReviews(id, pageNum, pageSize));
    }
}
