package com.example.trade.controller;

import com.example.trade.entity.LevelInfo;
import com.example.trade.entity.PageBean;
import com.example.trade.entity.PointLog;
import com.example.trade.entity.Result;
import com.example.trade.entity.SignResult;
import com.example.trade.entity.SignSummary;
import com.example.trade.entity.User;
import com.example.trade.entity.UserProfileDTO;
import com.example.trade.entity.UserUpdateDTO;
import com.example.trade.except.BusinessException;
import com.example.trade.service.LevelService;
import com.example.trade.service.SignService;
import com.example.trade.service.UserService;
import com.example.trade.utils.JWTUtil;
import com.example.trade.utils.ThreadLocalUtil;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.util.DigestUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * @author maofan
 * @create 2026-10-24 21:16
 */
@Validated
@RestController
@RequestMapping("user")
public class UserController {

    private static final String BEARER_PREFIX = "Bearer ";
    @Autowired
    private BCryptPasswordEncoder passwordEncoder;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private UserService userService;

    @Autowired
    private LevelService levelService;

    @Autowired
    private SignService signService;

    @Autowired
    private JWTUtil jwtUtil;

    @PostMapping("register")
    public Result register(@NotBlank(message = "用户名不能为空") @Size(min = 5, max = 16, message = "用户名长度需在 5~16 之间") String username,
                           @NotBlank(message = "密码不能为空") @Size(min = 5, max = 16, message = "密码长度需在 5~16 之间") String password) {
        User byUsername = userService.findByUsername(username);
        if (byUsername != null) {
            throw new BusinessException("用户已存在");
        }
        try {
            userService.register(username, password);
        } catch (DuplicateKeyException e) {
            // 先查后插之间有并发窗口，撞唯一键时给出和业务异常一致的提示
            throw new BusinessException("用户已存在");
        }
        return Result.success();
    }

    @PostMapping("login")
    public Result login(@NotBlank(message = "用户名不能为空") @Size(min = 5, max = 16, message = "用户名长度需在 5~16 之间") String username,
                        @NotBlank(message = "密码不能为空") @Size(min = 5, max = 16, message = "密码长度需在 5~16 之间") String password) {
        User byUsername = userService.findByUsername(username);
        if (byUsername == null) {
            throw new BusinessException("用户名或密码错误");
        }
//        String s = DigestUtils.md5DigestAsHex(password.getBytes());
//        if (!byUsername.getPassword().equals(s)) {
        //这是 Spring Security 中 `PasswordEncoder` 的标准设计，核心原理是：**它不会把密文 “解密” 成明文对比，而是从密文中提取盐和算法参数，
        // 用相同规则对明文重新计算哈希，再对比哈希结果**。
        if (!passwordEncoder.matches(password,byUsername.getPassword())) {
            throw new BusinessException("用户名或密码错误");
        }
        Map<String, Object> map = new HashMap<>();
        map.put("id", byUsername.getId());
        map.put("username", byUsername.getUsername());
        String token = jwtUtil.genToken(map);
        stringRedisTemplate.opsForValue().set(token, token, 1, TimeUnit.HOURS);
        return Result.success(token);
    }

    @GetMapping("userInfo")
    public Result<User> userInfo() {
        return Result.success(userService.userInfo());
    }

    /** 用专用 DTO：不再被迫传 username，也挡住 id / password 等字段 */
    @PutMapping("update")
    public Result update(@Valid @RequestBody UserProfileDTO dto) {
        User user = new User();
        user.setNickname(dto.getNickname());
        user.setEmail(dto.getEmail());
        userService.update(user);
        return Result.success();
    }

    @PatchMapping({"updateAvatar", "updateA"})
    public Result updateA(@Valid @RequestBody UserUpdateDTO userUpdateDTO) {
        userService.updateA(userUpdateDTO.getAvatarUrl());
        return Result.success();
    }

    @PatchMapping("updatePwd")
    public Result updatePwd(@RequestBody Map<String, String> map,
                            @RequestHeader("Authorization") String token) {
        String oldPwd = map.get("old_pwd");
        String newPwd = map.get("new_pwd");
        String rePwd = map.get("re_pwd");
        if (oldPwd == null || newPwd == null || rePwd == null) {
            throw new BusinessException("输入参数不完整");
        }
        if (newPwd.length() < 5 || newPwd.length() > 16) {
            throw new BusinessException("密码长度需在 5~16 之间");
        }
        if (!newPwd.equals(rePwd)) {
            throw new BusinessException("两次密码输入不一致");
        }
        String username = (String) ThreadLocalUtil.get().get("username");
        User byUsername = userService.findByUsername(username);
        if (byUsername == null) {
            throw new BusinessException("用户不存在");
        }
//        String s = DigestUtils.md5DigestAsHex(oldPwd.getBytes());
//        if (!s.equals(byUsername.getPassword())) {
        if (!passwordEncoder.matches(oldPwd, byUsername.getPassword())) {
            throw new BusinessException("原密码错误");
        }
        userService.updatePwd(username, passwordEncoder.encode(rePwd));

        // Redis 里存的是去掉 Bearer 前缀的裸 token，删之前必须同样处理，
        // 否则前端按标准带 "Bearer xxx" 时删错 key，旧 token 还能用满 1 小时。
        String redisKey = token.startsWith(BEARER_PREFIX)
                ? token.substring(BEARER_PREFIX.length()) : token;
        stringRedisTemplate.delete(redisKey);
        return Result.success();
    }

    // 积分等级 / 签到

    /** 当前登录用户的积分等级信息（积分、等级、下一级门槛、今日已发布数） */
    @GetMapping("level")
    public Result<LevelInfo> level() {
        return Result.success(levelService.info(ThreadLocalUtil.getUserId()));
    }

    /** 每日签到：BitMap 判重 + 发分（基础 +1，连签每满 7 天额外 +5） */
    @PostMapping("sign")
    public Result<SignResult> sign() {
        return Result.success(signService.sign());
    }

    /** 本月签到统计：已签天数、连续天数、今天是否已签 */
    @GetMapping("sign/count")
    public Result<SignSummary> signCount() {
        return Result.success(signService.summary());
    }

    /** 积分流水分页（对账用） */
    @GetMapping("point/log")
    public Result<PageBean<PointLog>> pointLog(
            @RequestParam(defaultValue = "1") @Min(1) Integer pageNum,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) Integer pageSize) {
        return Result.success(levelService.logs(ThreadLocalUtil.getUserId(), pageNum, pageSize));
    }
}
