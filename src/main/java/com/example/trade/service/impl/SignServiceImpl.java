package com.example.trade.service.impl;

import com.example.trade.entity.SignResult;
import com.example.trade.entity.SignSummary;
import com.example.trade.except.BusinessException;
import com.example.trade.service.LevelService;
import com.example.trade.service.SignService;
import com.example.trade.utils.RedisKeys;
import com.example.trade.utils.ThreadLocalUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@Service
@Slf4j
public class SignServiceImpl implements SignService {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private LevelService levelService;

    @Override
    public SignResult sign() {
        Integer userId = ThreadLocalUtil.getUserId();
        LocalDate today = LocalDate.now();
        String month = today.format(MONTH_FMT);
        String monthKey = RedisKeys.SIGN + userId + ":" + month;
        long offset = today.getDayOfMonth() - 1L;

        // SETBIT 返回这一位原来的值：true 说明今天已经签过，false 说明这次是首次
        Boolean old = stringRedisTemplate.execute((RedisCallback<Boolean>)
                c -> c.stringCommands().setBit(raw(monthKey), offset, true));
        if (Boolean.TRUE.equals(old)) {
            throw new BusinessException("今天已经签到过了");
        }

        try {
            // 当月 key 到次月 1 号自动过期，不然每个用户每月都会留一个永久 key
            stringRedisTemplate.expireAt(monthKey, nextMonthStart(today));

            String streakKey = RedisKeys.SIGN_STREAK + userId;
            int prevCount = 0;
            LocalDate lastDate = null;
            Object countObj = stringRedisTemplate.opsForHash().get(streakKey, "count");
            Object dateObj = stringRedisTemplate.opsForHash().get(streakKey, "lastDate");
            if (countObj != null) {
                prevCount = Integer.parseInt(countObj.toString());
            }
            if (dateObj != null) {
                lastDate = LocalDate.parse(dateObj.toString());
            }

            int streak;
            if (lastDate != null && lastDate.equals(today.minusDays(1))) {
                streak = prevCount + 1;
            } else if (lastDate != null && lastDate.equals(today)) {
                streak = Math.max(prevCount, 1);
            } else {
                streak = 1;
            }

            // 发分：基础 +1；连续天数每满 7 天额外 +5
            int gained = levelService.addPoints(userId, 1, LevelService.REASON_SIGN, null);
            if (streak % 7 == 0) {
                gained += levelService.addPoints(userId, 5, LevelService.REASON_SIGN_STREAK, null);
            }

            Map<String, String> hash = new HashMap<>();
            hash.put("count", String.valueOf(streak));
            hash.put("lastDate", today.toString());
            stringRedisTemplate.opsForHash().putAll(streakKey, hash);
            stringRedisTemplate.expire(streakKey, Duration.ofDays(40));

            return new SignResult(true, gained, streak, (int) bitCount(monthKey));
        } catch (RuntimeException e) {
            // 发分失败要把今天这一位恢复成 0，否则用户今天再也签不了
            try {
                stringRedisTemplate.execute((RedisCallback<Boolean>)
                        c -> c.stringCommands().setBit(raw(monthKey), offset, false));
            } catch (Exception ex) {
                log.error("签到失败回滚位图失败, key={}, offset={}", monthKey, offset, ex);
            }
            throw e;
        }
    }

    @Override
    public SignSummary summary() {
        Integer userId = ThreadLocalUtil.getUserId();
        LocalDate today = LocalDate.now();
        String month = today.format(MONTH_FMT);
        String monthKey = RedisKeys.SIGN + userId + ":" + month;
        long offset = today.getDayOfMonth() - 1L;

        Boolean signed = stringRedisTemplate.execute((RedisCallback<Boolean>)
                c -> c.stringCommands().getBit(raw(monthKey), offset));
        int monthDays = (int) bitCount(monthKey);

        int streak = 0;
        String streakKey = RedisKeys.SIGN_STREAK + userId;
        Object countObj = stringRedisTemplate.opsForHash().get(streakKey, "count");
        Object dateObj = stringRedisTemplate.opsForHash().get(streakKey, "lastDate");
        if (countObj != null && dateObj != null) {
            LocalDate lastDate = LocalDate.parse(dateObj.toString());
            // 最后一次签到是今天或昨天才算连续，否则已经断签，连续天数归 0
            if (lastDate.equals(today) || lastDate.equals(today.minusDays(1))) {
                streak = Integer.parseInt(countObj.toString());
            }
        }
        return new SignSummary(today.format(DateTimeFormatter.ofPattern("yyyy-MM")),
                monthDays, streak, Boolean.TRUE.equals(signed));
    }

    private long bitCount(String key) {
        Long v = stringRedisTemplate.execute((RedisCallback<Long>)
                c -> c.stringCommands().bitCount(raw(key)));
        return v == null ? 0L : v;
    }

    private byte[] raw(String key) {
        return key.getBytes(StandardCharsets.UTF_8);
    }

    private Instant nextMonthStart(LocalDate today) {
        return today.withDayOfMonth(1).plusMonths(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant();
    }
}
