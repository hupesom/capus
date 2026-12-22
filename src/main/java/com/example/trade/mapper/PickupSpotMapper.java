package com.example.trade.mapper;

import com.example.trade.entity.PickupSpot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 校园面交点字典 */
@Mapper
public interface PickupSpotMapper {

    @Select("select * from pickup_spot order by id")
    List<PickupSpot> list();

    @Select("select * from pickup_spot where name = #{name}")
    PickupSpot findByName(@Param("name") String name);
}
