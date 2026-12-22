package com.example.trade.service.impl;

import com.example.trade.entity.Goods;
import com.example.trade.entity.Orders;
import com.example.trade.entity.PageBean;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.GoodsMapper;
import com.example.trade.mapper.OrdersMapper;
import com.example.trade.mapper.ReviewMapper;
import com.example.trade.service.GeoService;
import com.example.trade.service.LevelService;
import com.example.trade.service.OrdersService;
import com.example.trade.utils.RedisKeys;
import com.example.trade.utils.ThreadLocalUtil;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @author maofan
 * @create 2026-10-26 14:08
 */
@Service
@Slf4j
public class OrdersServiceImpl implements OrdersService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private GoodsMapper goodsMapper;
    @Autowired
    private OrdersMapper ordersMapper;
    @Autowired
    private ReviewMapper reviewMapper;
    @Autowired
    private LevelService levelService;
    @Autowired
    private GeoService geoService;

    /** 事务提交后再执行（没开事务就立即执行） */
    private void runAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /**
     * 缓存必须在事务提交后删。提交前删的话，并发读可能把旧数据回填进缓存，
     * 提交后 DB 已是「已售出」而缓存还显示「在售」，一直脏到 TTL 过期。
     */
    private void evictDetailAfterCommit(Long goodsId) {
        runAfterCommit(() -> {
            try {
                stringRedisTemplate.delete(RedisKeys.GOODS_DETAIL + goodsId);
            } catch (Exception e) {
                log.error("删除商品详情缓存失败, id={}", goodsId, e);
            }
        });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void add(Orders orders) {
        Integer buyerId = ThreadLocalUtil.getUserId();
        if (orders.getGoodsId() == null) {
            throw new BusinessException("请选择要购买的商品");
        }

        Goods goods = goodsMapper.detail(orders.getGoodsId());
        if (goods == null) {
            throw new BusinessException("商品不存在");
        }
        if (goods.getStatus() == null || goods.getStatus() != 1) {
            throw new BusinessException("商品已售出或已下架");
        }
        if (goods.getSellerId() != null && goods.getSellerId().equals(buyerId)) {
            throw new BusinessException("不能购买自己发布的商品");
        }

        // 价格、买卖双方、订单号全部由服务端决定
        orders.setPrice(goods.getPrice());
        orders.setSellerId(goods.getSellerId());
        orders.setBuyerId(buyerId);
        orders.setOrderNo(generateOrderNo());
        ordersMapper.add(orders);

        // 乐观锁：status=1 才改得动，0 行说明被抢先买走 → 抛异常 → 事务回滚
        if (goodsMapper.markSold(goods.getId()) == 0) {
            throw new BusinessException("手慢了，该商品已被其他买家买走");
        }
        evictDetailAfterCommit(goods.getId());
        // 已售出：事务提交后从 GEO 摘掉（事务回滚时商品仍是在售，不能提前摘）
        final Long soldGoodsId = goods.getId();
        runAfterCommit(() -> geoService.remove(soldGoodsId));
    }

    private String generateOrderNo() {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return timestamp + random;
    }

    @Override
    public PageBean<Orders> mine(String role, Integer pageNum, Integer pageSize) {
        int p = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int s = (pageSize == null || pageSize < 1) ? 10 : Math.min(pageSize, 50);
        Integer userId = ThreadLocalUtil.getUserId();
        PageHelper.startPage(p, s);
        List<Orders> list = ordersMapper.mine(role, userId);
        PageInfo<Orders> pageInfo = new PageInfo<>(list);

        // 标出当前用户是否已评价（补齐「是否已评」展示，不改表结构、不改订单三态）
        if (!list.isEmpty()) {
            List<Long> ids = new ArrayList<>();
            for (Orders o : list) {
                if (o.getId() != null) {
                    ids.add(o.getId());
                }
            }
            Set<Long> reviewed = ids.isEmpty()
                    ? Collections.emptySet()
                    : new HashSet<>(reviewMapper.findReviewedOrderIds(userId, ids));
            for (Orders o : list) {
                o.setReviewed(reviewed.contains(o.getId()));
            }
        }

        PageBean<Orders> pageBean = new PageBean<>();
        pageBean.setItems(pageInfo.getList());
        pageBean.setTotal((int) pageInfo.getTotal());
        return pageBean;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void confirm(Integer status, Long id) {
        if (status == null || (status != 2 && status != 3)) {
            throw new BusinessException("订单状态只能是 2(确认收货) 或 3(取消)");
        }
        Integer userId = ThreadLocalUtil.getUserId();
        Orders order = ordersMapper.detail(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        boolean buyer = order.getBuyerId() != null && order.getBuyerId().equals(userId);
        boolean seller = order.getSellerId() != null && order.getSellerId().equals(userId);
        if (!buyer && !seller) {
            throw new BusinessException("无权操作该订单");
        }
        if (order.getStatus() == null || order.getStatus() != 1) {
            throw new BusinessException("订单已完成或已取消，不能重复操作");
        }
        if (status == 2 && !buyer) {
            throw new BusinessException("只有买家可以确认收货");
        }

        int rows = ordersMapper.confirm(status, id, userId);
        if (rows == 0) {
            throw new BusinessException("订单不存在或无权操作");
        }
        if (status == 2) {
            // 订单完成：买卖双方各 +10 积分（流水挂在订单 id 上）
            levelService.addPoints(order.getBuyerId(), 10, LevelService.REASON_ORDER_DONE, order.getId());
            levelService.addPoints(order.getSellerId(), 10, LevelService.REASON_ORDER_DONE, order.getId());
        } else {
            // 取消方 -2 积分
            levelService.addPoints(userId, -2, LevelService.REASON_ORDER_CANCEL, order.getId());
            // 取消后商品回到在售，否则 status 永远卡在 2，这件商品再也卖不掉
            goodsMapper.restoreOnSale(order.getGoodsId());
            evictDetailAfterCommit(order.getGoodsId());
            // 回在售且原来带坐标：事务提交后放回 GEO
            Goods restored = goodsMapper.detail(order.getGoodsId());
            if (restored != null && restored.getLongitude() != null && restored.getLatitude() != null) {
                runAfterCommit(() -> geoService.add(restored));
            }
        }
    }
}
