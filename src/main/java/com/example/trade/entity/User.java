package com.example.trade.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户实体。
 * password 带 @JsonIgnore，/user/userInfo 不会把密码哈希返回给前端。
 * 修改资料请用 UserProfileDTO，不要直接拿这个实体当入参。
 */
@Data
public class User {
    private Integer id;
    @Size(min = 5, max = 16)
    @NotBlank
    private String username;
    @JsonIgnore
    @Size(min = 5, max = 16)
    private String password;
    @Size(min = 1, max = 10)
    @NotBlank
    private String nickname;
    @Email
    private String email;
    private String userPic;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
