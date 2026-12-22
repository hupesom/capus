package com.example.trade.service.impl;

import com.example.trade.entity.PickupSpot;
import com.example.trade.except.BusinessException;
import com.example.trade.mapper.PickupSpotMapper;
import com.example.trade.service.PickupSpotService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class PickupSpotServiceImpl implements PickupSpotService {

    @Autowired
    private PickupSpotMapper pickupSpotMapper;

    @Override
    public List<PickupSpot> list() {
        return pickupSpotMapper.list();
    }

    @Override
    public PickupSpot requireByName(String name) {
        PickupSpot spot = pickupSpotMapper.findByName(name);
        if (spot == null) {
            throw new BusinessException("面交点不存在：" + name);
        }
        return spot;
    }
}
