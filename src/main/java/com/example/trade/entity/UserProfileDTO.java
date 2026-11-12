package com.example.trade.entity;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改资料的入参。
 *
 * 不直接收 User 实体：User 上 username/nickname 带 @NotBlank，
 * 但 /user/update 的 SQL 只更新 nickname 和 email，客户端却被迫传 username。
 * 用专用 DTO 同时避免客户端塞 id / password 等不该改的字段。
 */
@Data
public class UserProfileDTO {

    @NotBlank(message = "昵称不能为空")
    @Size(min = 1, max = 10, message = "昵称长度需在 1~10 之间")
    private String nickname;

    @Email(message = "邮箱格式不正确")
    private String email;
}
