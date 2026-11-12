package com.example.trade.controller;

import com.example.trade.entity.FavoriteItem;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.Result;
import com.example.trade.service.FavoritesService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * @author maofan
 * @create 2026-10-26 12:52
 */
@Validated
@RestController
@RequestMapping("favorite")
public class FavoritesController {

    @Autowired
    private FavoritesService favoritesService;

    @PostMapping
    public Result add(@NotNull(message = "商品id不能为空") Long goodsId) {
        favoritesService.add(goodsId);
        return Result.success();
    }

    @DeleteMapping
    public Result delete(@NotNull(message = "商品id不能为空") Long goodsId) {
        favoritesService.delete(goodsId);
        return Result.success();
    }

    @GetMapping("mine")
    public Result<PageBean<FavoriteItem>> list(
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) Integer pageSize) {
        return Result.success(favoritesService.list(pageNum, pageSize));
    }
}
