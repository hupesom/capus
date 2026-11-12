package com.example.trade.controller;

import com.example.trade.entity.Category;
import com.example.trade.entity.Result;
import com.example.trade.service.CategoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @author maofan
 * @create 2026-10-26 9:40
 */
@Validated
@RestController
@RequestMapping("category")
public class CategoryController {

    @Autowired
    private CategoryService categoryService;

    @PostMapping
    public Result add(@NotBlank(message = "类目名称不能为空") @Size(max = 50) String categoryName,
                      @NotBlank(message = "类目别名不能为空") @Size(max = 50) String categoryAlias) {
        categoryService.add(categoryName, categoryAlias);
        return Result.success();
    }

    @GetMapping
    public Result<List<Category>> list() {
        return Result.success(categoryService.list());
    }

    @GetMapping("detail")
    public Result<Category> detail(@NotNull(message = "类目id不能为空") Long id) {
        return Result.success(categoryService.detail(id));
    }

    @PutMapping
    public Result update(@Valid @RequestBody Category category) {
        categoryService.update(category);
        return Result.success();
    }

    @DeleteMapping
    public Result delete(@NotNull(message = "类目id不能为空") Long id) {
        categoryService.delete(id);
        return Result.success();
    }
}
