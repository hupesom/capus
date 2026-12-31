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

/**
 * 每日签到。
 *
 * 用到的 Redis 结构（两条 key）：
 * 1) sign:<userId>:<yyyyMM>  —— 一条月签到位图。
 *    第 N 天签到就把第 N-1 位（从 0 开始数）置成 1。
 *    例：12 月 3 号签到，就把下标 2 这一位置 1。
 *    好处：一个月最多 31 位，一条很小的字符串就能记住「哪天签了」；
 *    BITCOUNT 一下就知道本月签了几天。
 * 2) sign:streak:<userId>    —— 一个 Hash，存两个字段：
 *    count    = 当前连续签到天数
 *    lastDate = 最后一次签到的日期（yyyy-MM-dd）
 *    用来算「连续几天」以及判断「满 7 天送奖励分」。
 */
@Service
@Slf4j
public class SignServiceImpl implements SignService {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private LevelService levelService;

    /**
     * 执行「今天签到」。
     *
     * 整体流程分五步：
     * 第一步：把月签到位图的「今天这一位」从 0 改成 1；如果本来就是 1，说明今天签过了，直接报错。
     * 第二步：读 Hash 里的连续天数和上次签到日期，算出「今天这一次签到之后连续了几天」（streak）。
     * 第三步：发积分：基础 +1 分；如果连续天数刚好是 7 的倍数，再额外 +5 分。
     * 第四步：把新的连续天数和今天的日期写回 Hash。
     * 第五步：拼返回结果（这次加了积分多少、连续几天、本月累计签了几天）。
     * 如果第二到第五步中途抛异常，要把第一步改掉的位图位改回 0，否则今天永远签不了。
     */
    @Override
    public SignResult sign() {
        Integer userId = ThreadLocalUtil.getUserId();
        LocalDate today = LocalDate.now();
        String month = today.format(MONTH_FMT);
        // 月签到位图的 key，例如 sign:8:202612
        String monthKey = RedisKeys.SIGN + userId + ":" + month;
        // 位图下标从 0 开始：1 号对应第 0 位，31 号对应第 30 位。
        // 所以「今天是几号」减 1 就是今天签到要改的那一位。
        long offset = today.getDayOfMonth() - 1L;

        // SETBIT 的返回值是「这一位原来的值」：
        //   false/null → 原来是 0，今天是第一次签，继续往下走；
        //   true       → 原来是 1，今天已经签过了，直接抛业务异常（由全局异常处理转成提示）。
        // 这一步本身就是原子操作，两个并发请求同时进来也只有一个能把 0 变成 1。
        Boolean old = stringRedisTemplate.execute((RedisCallback<Boolean>)
                c -> c.stringCommands().setBit(raw(monthKey), offset, true));
        if (Boolean.TRUE.equals(old)) {
            throw new BusinessException("今天已经签到过了");
        }

        try {
            // 位图按月分 key：让这个 key 到下个月 1 号 0 点自动过期，
            // 否则每个用户每月都会留下一个永远不过期的 key。
            stringRedisTemplate.expireAt(monthKey, nextMonthStart(today));

            // 读连续签到记录：count 是上次算出来的连续天数，lastDate 是上次签到的日期。
            // 两个字段都先给默认值，key 不存在（新用户或记录已过期）时也不会出错。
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

            // 算「今天签完算连了几天」。三个分支：
            //  1) 上次签到正好是昨天 → 中间没断，昨天是 prevCount 天，今天就是 prevCount + 1 天。
            //     例如昨天记录 count=3、lastDate=昨天，今天签完 streak 就是 4。
            //     （streak = prevCount + 1 就是这个意思，prevCount 不是「今天之前这几天」，
            //       而是「截至上次签到那天为止连续了几天」。）

            //  2) 上次签到日期已经是今天 → 说明位图说「没签」但 Hash 说「今天签过」，两者不一致
            //     （比如位图被人工清过）。这种情况不把连续天数涨到 2、3 号，保持原值不动。
            //     正常流程走不到这里，因为上面 SETBIT 已经把重复签到拦掉了，属于兜底。

            //  3) 其他情况（从没签过、或者上次签到是前天或更早）→ 连续已断，从 1 重新开始数。
            int streak;
            if (lastDate != null && lastDate.equals(today.minusDays(1))) {
                streak = prevCount + 1;
            } else if (lastDate != null && lastDate.equals(today)) {
                streak = Math.max(prevCount, 1);
            } else {
                streak = 1;
            }

            // 发分：基础 +1；连续天数每满 7 天（7、14、21……）额外 +5。
            // addPoints 内部会更新用户积分并写积分流水，返回实际加了多少分。
            int gained = levelService.addPoints(userId, 1, LevelService.REASON_SIGN, null);
            if (streak % 7 == 0) {
                gained += levelService.addPoints(userId, 5, LevelService.REASON_SIGN_STREAK, null);
            }

            // 把新的连续天数和今天的日期覆盖写回 Hash，并设置 40 天过期：
            // 40 天没签到，这条记录自动消失，之后再签也自然是从 1 开始。
            Map<String, String> hash = new HashMap<>();
            hash.put("count", String.valueOf(streak));
            hash.put("lastDate", today.toString());
            stringRedisTemplate.opsForHash().putAll(streakKey, hash);
            stringRedisTemplate.expire(streakKey, Duration.ofDays(40));

            // 返回：这次签到成功的标记、本次获得的积分、当前连续天数、本月累计签到天数（BITCOUNT）。
            return new SignResult(true, gained, streak, (int) bitCount(monthKey));
        } catch (RuntimeException e) {
            // 只要中途有一步失败（发分失败、写 Hash 失败等），就把今天这一位从 1 改回 0。
            // 不改回去的话，位图认为今天已经签过，用户当天再也点不了签到了。
            // 回滚本身也包一层 try：即使回滚失败，也只记日志，然后把原异常继续抛出去。
            try {
                stringRedisTemplate.execute((RedisCallback<Boolean>)
                        c -> c.stringCommands().setBit(raw(monthKey), offset, false));
            } catch (Exception ex) {
                log.error("签到失败回滚位图失败, key={}, offset={}", monthKey, offset, ex);
            }
            throw e;
        }
    }

    /**
     * 查签到概况（不签到，只查询）：给页面展示三个数。
     * 1) 本月累计签到天数：对本月位图做 BITCOUNT（数一数有多少位是 1）。
     * 2) 当前连续签到天数：读 Hash，只有「最后签到日期是今天或昨天」才算还连着；
     *    如果是前天或更早，说明已经断签，连续天数按 0 返回（但记录本身不删）。
     * 3) 今天签没签：读位图上今天这一位（GETBIT）是 1 还是 0。
     */
    @Override
    public SignSummary summary() {
        Integer userId = ThreadLocalUtil.getUserId();
        LocalDate today = LocalDate.now();
        String month = today.format(MONTH_FMT);
        String monthKey = RedisKeys.SIGN + userId + ":" + month;
        long offset = today.getDayOfMonth() - 1L;

        // 取位图上「今天」这一位：1 = 今天已签，0/null = 今天没签。
        Boolean signed = stringRedisTemplate.execute((RedisCallback<Boolean>)
                c -> c.stringCommands().getBit(raw(monthKey), offset));
        // 整个月位图里 1 的个数，就是本月签到的总天数。
        int monthDays = (int) bitCount(monthKey);

        // 连续天数默认为 0；只有最后一次签到是今天或昨天，Hash 里的 count 才还有效。
        int streak = 0;
        String streakKey = RedisKeys.SIGN_STREAK + userId;
        Object countObj = stringRedisTemplate.opsForHash().get(streakKey, "count");
        Object dateObj = stringRedisTemplate.opsForHash().get(streakKey, "lastDate");
        if (countObj != null && dateObj != null) {
            LocalDate lastDate = LocalDate.parse(dateObj.toString());
            // 最后一次签到是今天：连续天数就是 count 本身；
            // 最后一次签到是昨天：今天还没签，但链子还没断，count 照样展示；
            // 再早：已经断签，streak 保持 0。
            if (lastDate.equals(today) || lastDate.equals(today.minusDays(1))) {
                streak = Integer.parseInt(countObj.toString());
            }
        }
        return new SignSummary(today.format(DateTimeFormatter.ofPattern("yyyy-MM")),
                monthDays, streak, Boolean.TRUE.equals(signed));
    }

    /** 数一数某个位图 key 里有多少位是 1（Redis 的 BITCOUNT 命令）；key 不存在时返回 0 */
    private long bitCount(String key) {
        Long v = stringRedisTemplate.execute((RedisCallback<Long>)
                c -> c.stringCommands().bitCount(raw(key)));
        return v == null ? 0L : v;
    }

    /** Redis 底层要的是字节数组，Java 的 String key 先按 UTF-8 转成 byte[] */
    private byte[] raw(String key) {
        return key.getBytes(StandardCharsets.UTF_8);
    }

    /** 算「下个月 1 号 0 点」这个时间点，给月签到位图设过期时间用 */
    private Instant nextMonthStart(LocalDate today) {
        return today.withDayOfMonth(1).plusMonths(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant();
    }
}
