package com.example.trade.service;

import com.example.trade.entity.PickupSpot;

import java.util.List;

/** 校园面交点字典 */
public interface PickupSpotService {

    List<PickupSpot> list();

    /** 按名称取面交点，不存在抛 BusinessException */
    PickupSpot requireByName(String name);
}
