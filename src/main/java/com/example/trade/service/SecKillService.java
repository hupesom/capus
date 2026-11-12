package com.example.trade.service;

/** 秒杀：单件二手商品的抢购，库存由 Redis 控制，成交仍走普通下单链路 */
public interface SecKillService {

    /** 发起一轮秒杀（只能给自己发布的在售商品发起） */
    void prepare(Long goodsId);

    String secKill(Long goodsId);
}
