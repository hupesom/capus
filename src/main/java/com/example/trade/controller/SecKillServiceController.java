package com.example.trade.controller;

import com.example.trade.entity.Result;
import com.example.trade.service.SecKillService;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author hupesom
 * @create 2026-11-08 14:56
 */
@Validated
@RestController
@RequestMapping("secKill")
public class SecKillServiceController {

    @Autowired
    private SecKillService secKillService;

    @PostMapping("prepare")
    public Result prepare(@NotNull(message = "商品id不能为空") Long goodsId) {
        secKillService.prepare(goodsId);
        return Result.success();
    }

    @PostMapping("{goodsId}")
    public Result<String> secKill(@PathVariable Long goodsId) {
        return Result.success(secKillService.secKill(goodsId));
    }
}
