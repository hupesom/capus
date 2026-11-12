package com.example.trade.controller;

import com.example.trade.entity.Orders;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.Result;
import com.example.trade.service.OrdersService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * @author maofan
 * @create 2026-10-26 14:07
 */
@Validated
@RestController
@RequestMapping("orders")
public class OrdersController {

    @Autowired
    private OrdersService ordersService;

    @PostMapping
    public Result add(@Valid @RequestBody Orders orders) {
        ordersService.add(orders);
        return Result.success();
    }

    @GetMapping("mine")
    public Result<PageBean<Orders>> mine(
            @RequestParam(defaultValue = "buy") String role,
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) Integer pageSize) {
        return Result.success(ordersService.mine(role, pageNum, pageSize));
    }

    @PatchMapping("confirm")
    public Result confirm(@NotNull(message = "状态不能为空") Integer status,
                          @NotNull(message = "订单id不能为空") Long id) {
        ordersService.confirm(status, id);
        return Result.success();
    }
}
