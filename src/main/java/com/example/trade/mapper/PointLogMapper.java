package com.example.trade.mapper;

import com.example.trade.entity.PointLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 积分流水 */
@Mapper
public interface PointLogMapper {

    @Insert("insert into point_log (user_id, delta, reason, ref_id) " +
            "values (#{userId}, #{delta}, #{reason}, #{refId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void add(PointLog pointLog);

    /** 今天因评价（好评/差评）产生的积分流水条数，用于「每天最多计 3 条」的防刷上限 */
    @Select("select count(*) from point_log where user_id = #{userId} " +
            "and reason in ('review_good','review_bad') and create_time >= curdate()")
    int countTodayReviewPoints(@Param("userId") Integer userId);

    @Select("select * from point_log where user_id = #{userId} order by create_time desc, id desc")
    List<PointLog> listByUser(@Param("userId") Integer userId);
}
