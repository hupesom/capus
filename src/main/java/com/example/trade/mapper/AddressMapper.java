package com.example.trade.mapper;

import com.example.trade.entity.Address;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * @author maofan
 * @create 2026-10-27 20:18
 */
@Mapper
public interface AddressMapper {

    @Insert("insert into address(user_id,receiver,phone,address,is_default) " +
            "values (#{userId},#{receiver},#{phone},#{address},coalesce(#{isDefault},0))")
    void add(Address address);

    @Select("select * from address where user_id=#{userId} order by is_default desc,id desc")
    List<Address> list(@Param("userId") Integer userId);

    @Select("select * from address where user_id=#{userId} and id=#{id}")
    Address detail(@Param("id") Long id, @Param("userId") Integer userId);

    @Update("update address set receiver=#{receiver},phone=#{phone},address=#{address}," +
            "update_time=now() where id=#{id} and user_id=#{userId}")
    int update(Address address);

    @Delete("delete from address where id=#{id} and user_id=#{userId}")
    int delete(@Param("id") Long id, @Param("userId") Integer userId);

    @Update("update address set is_default=0 where user_id=#{userId}")
    int clearDefault(@Param("userId") Integer userId);

    @Update("update address set is_default=1 where id=#{id} and user_id=#{userId}")
    int setDefault(@Param("id") Long id, @Param("userId") Integer userId);
}
