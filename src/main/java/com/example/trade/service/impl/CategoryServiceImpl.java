package com.example.trade.service.impl;

import com.example.trade.entity.Category;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.CategoryMapper;
import com.example.trade.service.CategoryService;
import com.example.trade.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author maofan
 * @create 2026-10-26 9:41
 */
@Service
public class CategoryServiceImpl implements CategoryService {

    @Autowired
    private CategoryMapper categoryMapper;

    @Override
    public void add(String categoryName, String categoryAlias) {
        categoryMapper.add(categoryName, categoryAlias, ThreadLocalUtil.getUserId());
    }

    @Override
    public List<Category> list() {
        return categoryMapper.list();
    }

    @Override
    public Category detail(Long id) {
        return categoryMapper.detail(id);
    }

    @Override
    public void update(Category category) {
        int rows = categoryMapper.update(category, ThreadLocalUtil.getUserId());
        if (rows == 0) {
            throw new BusinessException("类目不存在或无权修改");
        }
    }

    @Override
    public void delete(Long id) {
        int rows = categoryMapper.delete(id, ThreadLocalUtil.getUserId());
        if (rows == 0) {
            throw new BusinessException("类目不存在或无权删除");
        }
    }
}
