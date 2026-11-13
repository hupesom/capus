package com.example.trade.entity;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * @author maofan
 * @create 2026-10-24 20:48
 */
@Data
public class Address {
    private Long id;
    private Integer userId;

    @NotBlank(message = "联系人不能为空")
    private String receiver;

    @NotBlank(message = "联系电话不能为空")
    private String phone;

    @NotBlank(message = "地址不能为空")
    private String address;

    /** 0 否 / 1 是，对应数据库 tinyint */
    @Min(value = 0,message = "默认地址只能是0或者1")
    @Max(value = 1,message = "默认地址只能是0或者1")
    private Integer isDefault;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
