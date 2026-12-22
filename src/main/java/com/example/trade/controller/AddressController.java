package com.example.trade.controller;

import com.example.trade.entity.Address;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.Result;
import com.example.trade.service.AddressService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * @author maofan
 * @create 2026-10-27 20:19
 */
@Validated
@RestController
@RequestMapping("address")
public class AddressController {

    @Autowired
    private AddressService addressService;

    @PatchMapping("default")//局部更新 只提交要修改的字段
    public Result default1(@NotNull(message = "地址id不能为空") Long id) {
        addressService.default1(id);
        return Result.success();
    }

    @PostMapping
    public Result add(@Valid @RequestBody Address address) {
        addressService.add(address);
        return Result.success();
    }

    @GetMapping("list")
    public Result<PageBean<Address>> list() {
        return Result.success(addressService.list());
    }

    @GetMapping("detail")
    public Result detail(@NotNull(message = "地址id不能为空") Long id) {
        return Result.success(addressService.detail(id));
    }

    @PutMapping("update")//全量更新 客户端提交完整对象，覆盖原资源
    public Result update(@Valid @RequestBody Address address) {
        addressService.update(address);
        return Result.success();
    }

    @DeleteMapping
    public Result delete(@NotNull(message = "地址id不能为空") Long id) {
        addressService.delete(id);
        return Result.success();
    }
}
