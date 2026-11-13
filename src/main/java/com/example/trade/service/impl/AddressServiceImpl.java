package com.example.trade.service.impl;

import com.example.trade.entity.Address;
import com.example.trade.entity.PageBean;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.AddressMapper;
import com.example.trade.service.AddressService;
import com.example.trade.utils.ThreadLocalUtil;
import com.github.pagehelper.PageInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @author maofan
 * @create 2026-10-27 20:20
 */
@Service
public class AddressServiceImpl implements AddressService {

    @Autowired
    private AddressMapper addressMapper;

    @Override
    //新增默认地址会先清空旧默认地址，再插入新地址，这两步应该放在事务里
    @Transactional(rollbackFor = Exception.class)
    public void add(Address address) {
        address.setUserId(ThreadLocalUtil.getUserId());
        // is_default 是 NOT NULL 列，客户端不传时补 0，避免显式插 null 报 1048
        if (address.getIsDefault() == null) {
            address.setIsDefault(0);
        }
        if (address.getIsDefault() != 0 || address.getIsDefault() != 1) {
            throw new BusinessException("默认地址标记只能是0或者1");
        }
        //新增默认地址前，先清理掉当期用户其他默认地址
        if (address.getIsDefault() == 1) {
            addressMapper.clearDefault(address.getUserId());
        }

        addressMapper.add(address);
    }

    @Override
    public PageBean<Address> list() {
        List<Address> list = addressMapper.list(ThreadLocalUtil.getUserId());
        PageBean<Address> pageBean = new PageBean<>();
        PageInfo<Address> pageInfo = new PageInfo<>(list);
        pageBean.setTotal((int) pageInfo.getTotal());
        pageBean.setItems(pageInfo.getList());
        return pageBean;
    }

    @Override
    public Address detail(Long id) {
        // 直接带 user_id 查，不再先 getById 探存在性（那会泄露别人的地址是否存在）
        Address address = addressMapper.detail(id, ThreadLocalUtil.getUserId());
        if (address == null) {
            throw new BusinessException("地址不存在或无权查看");
        }
        return address;
    }

    @Override
    public void update(Address address) {
        address.setUserId(ThreadLocalUtil.getUserId());
        if (addressMapper.update(address) == 0) {
            throw new BusinessException("地址不存在或无权修改");
        }
    }

    @Override
    public void delete(Long id) {
        if (addressMapper.delete(id, ThreadLocalUtil.getUserId()) == 0) {
            throw new BusinessException("地址不存在或无权删除");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void default1(Long id) {
        Integer userId = ThreadLocalUtil.getUserId();
        addressMapper.clearDefault(userId);
        // 两步必须同事务：只清空不设置会留下「零个默认地址」
        if (addressMapper.setDefault(id, userId) == 0) {
            throw new BusinessException("地址不存在或无权操作");
        }
    }
}
