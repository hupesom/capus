package com.example.trade.mapper;

import com.example.trade.entity.Category;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * @author maofan
 * @create 2026-10-26 9:41
 */
@Mapper
public interface CategoryMapper {

    @Insert("insert into category(category_name,category_alias,create_user) values (#{categoryName},#{categoryAlias},#{createUser})")
    void add(@Param("categoryName") String categoryName,
             @Param("categoryAlias") String categoryAlias,
             @Param("createUser") Integer createUser);

    /** 类目全局可见，买家要按类目筛选商品 */
    @Select("select * from category order by id")
    List<Category> list();

    @Select("select * from category where id = #{id}")
    Category detail(@Param("id") Long id);

    /** SQL 在 CategoryMapper.xml，带 create_user 归属条件 */
    int update(Category category, @Param("createUser") Integer createUser);

    @Delete("delete from category where id = #{id} and create_user=#{createUser}")
    int delete(@Param("id") Long id, @Param("createUser") Integer createUser);
}
