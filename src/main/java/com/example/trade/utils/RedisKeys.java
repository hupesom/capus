package com.example.trade.utils;

/** Redis key 前缀集中管理，避免各 Service 里散落硬编码字符串拼错 */
public final class RedisKeys {

    public static final String GOODS_DETAIL = "goods:detail:";
    public static final String GOODS_VIEW = "goods:view:";
    /** 有浏览量待刷回的商品 id 集合，定时任务只处理这些，不用 keys/scan 全库扫 */
    public static final String GOODS_VIEW_DIRTY = "goods:view:dirty";
    public static final String LOCK_GOODS_DETAIL = "lock:goods:detail:";

    public static final String SECKILL_STOCK = "seckill:stock:";
    public static final String SECKILL_BUYERS = "seckill:buyers:";

    private RedisKeys() {
    }
}
