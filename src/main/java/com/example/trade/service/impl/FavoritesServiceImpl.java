package com.example.trade.service.impl;

import com.example.trade.entity.FavoriteItem;
import com.example.trade.entity.PageBean;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.FavoritesMapper;
import com.example.trade.service.FavoritesService;
import com.example.trade.utils.ThreadLocalUtil;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author maofan
 * @create 2026-10-26 12:53
 */
@Service
public class FavoritesServiceImpl implements FavoritesService {

    @Autowired
    private FavoritesMapper favoritesMapper;

    /** 一条 INSERT...SELECT 完成「存在 + 在售 + 插入」，无先查后插的竞态窗口 */
    @Override
    public void add(Long goodsId) {
        Integer userId = ThreadLocalUtil.getUserId();
        try {
            int rows = favoritesMapper.add(goodsId, userId);
            if (rows == 0) {
                throw new BusinessException("商品不存在或已下架，无法收藏");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException("该商品已收藏，请勿重复操作");
        }
    }

    @Override
    public void delete(Long goodsId) {
        int rows = favoritesMapper.delete(goodsId, ThreadLocalUtil.getUserId());
        if (rows == 0) {
            throw new BusinessException("未收藏该商品");
        }
    }

    @Override
    public PageBean<FavoriteItem> list(Integer pageNum, Integer pageSize) {
        int p = (pageNum == null || pageNum < 1) ? 1 : pageNum;
        int s = (pageSize == null || pageSize < 1) ? 10 : Math.min(pageSize, 50);
        PageHelper.startPage(p, s);
        List<FavoriteItem> list = favoritesMapper.list(ThreadLocalUtil.getUserId());

        PageBean<FavoriteItem> pageBean = new PageBean<>();
        PageInfo<FavoriteItem> pageInfo = new PageInfo<>(list);
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());
        return pageBean;
    }
}
