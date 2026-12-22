package com.example.trade.utils;

/** Redis key 前缀集中管理，避免各 Service 里散落硬编码字符串拼错 */
public final class RedisKeys {

    public static final String GOODS_DETAIL = "goods:detail:";
    public static final String GOODS_VIEW = "goods:view:";
    /** 有浏览量待刷回的商品 id 集合，定时任务只处理这些，不用 keys/scan 全库扫 */
    public static final String GOODS_VIEW_DIRTY = "goods:view:dirty";
    /** 商品浏览 UV（HyperLogLog），goods:uv:<goodsId> */
    public static final String GOODS_UV = "goods:uv:";
    public static final String LOCK_GOODS_DETAIL = "lock:goods:detail:";

    /** 商品坐标（GEO），member 是 goods.id 字符串 */
    public static final String GEO_GOODS = "geo:goods";

    /** 签到 BitMap：sign:<userId>:<yyyyMM>，offset = 当月第几天 - 1 */
    public static final String SIGN = "sign:";
    /** 连续签到：sign:streak:<userId>，hash 存 count / lastDate */
    public static final String SIGN_STREAK = "sign:streak:";

    public static final String SECKILL_STOCK = "seckill:stock:";
    public static final String SECKILL_BUYERS = "seckill:buyers:";

    private RedisKeys() {
    }
}
