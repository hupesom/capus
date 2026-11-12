package com.example.trade.entity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * @author maofan
 * @create 2026-10-24 20:50
 */
@Data
public class Category {
    @NotNull(message = "类目id不能为空")
    private Long id;

    @NotBlank(message = "类目名称不能为空")
    private String categoryName;

    @NotBlank(message = "类目别名不能为空")
    private String categoryAlias;

    private Integer createUser;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
