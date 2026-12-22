package com.example.trade.controller;

import com.example.trade.entity.Goods;
import com.example.trade.entity.NearbyGoods;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.Result;
import com.example.trade.service.GoodsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * @author maofan
 * @create 2026-10-26 10:14
 */
@Validated
@RestController
@RequestMapping("goods")
public class GoodsController {

    @Autowired
    private GoodsService goodsService;

    /** @Valid 不能省：类上的 @Validated 管不到 @RequestBody 对象里的字段约束 */
    @PostMapping
    public Result add(@Valid @RequestBody Goods goods) {
        goodsService.add(goods);
        return Result.success();
    }

    /** 分页参数给默认值，否则 PageHelper.startPage(Integer,Integer) 拆箱直接 NPE */
    @GetMapping
    public Result<PageBean<Goods>> get(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码从 1 开始") Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(value = 50, message = "每页最多 50 条") Integer pageSize,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword) {
        return Result.success(goodsService.get(pageNum, pageSize, categoryId, status, keyword));
    }

    @GetMapping("detail")
    public Result<Goods> detail(@NotNull(message = "商品id不能为空") Long id) {
        return Result.success(goodsService.detail(id));
    }

    @PutMapping
    public Result update(@Valid @RequestBody Goods goods) {
        goodsService.update(goods);
        return Result.success();
    }

    @PatchMapping("status")
    public Result status(@NotNull(message = "商品id不能为空") Long id,
                         @NotNull(message = "状态不能为空") Integer status) {
        goodsService.status(id, status);
        return Result.success();
    }

    @DeleteMapping
    public Result delete(@NotNull(message = "商品id不能为空") Long id) {
        goodsService.delete(id);
        return Result.success();
    }

    @GetMapping("mine")
    public Result<PageBean<Goods>> mine(
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) Integer pageSize) {
        return Result.success(goodsService.mine(pageNum, pageSize));
    }

    /**
     * 附近闲置：按距离升序返回在售商品。
     * 中心点两种传法：lng + lat（经纬度），或 spot（面交点名称，后端按字典取坐标）。
     * 例如：/goods/nearby?spot=图书馆南门&radiusKm=1
     */
    @GetMapping("nearby")
    public Result<PageBean<NearbyGoods>> nearby(
            @RequestParam(required = false) Double lng,
            @RequestParam(required = false) Double lat,
            @RequestParam(defaultValue = "2") Double radiusKm,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String spot,
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) Integer pageSize) {
        return Result.success(goodsService.nearby(lng, lat, radiusKm, categoryId, spot, pageNum, pageSize));
    }
}
