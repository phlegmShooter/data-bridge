package com.data.bridge.mapper;

import com.data.bridge.entity.DataSource;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import java.util.List;

@Mapper
public interface DataSourceMapper {
    
    @Select("SELECT * FROM t_datasource")
    List<DataSource> findAll();

    @Insert("INSERT INTO t_datasource(name, db_type, jdbc_url, username, password) " +
            "VALUES(#{name}, #{dbType}, #{jdbcUrl}, #{username}, #{password})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DataSource dataSource);

    @org.apache.ibatis.annotations.Update("UPDATE t_datasource SET name=#{name}, db_type=#{dbType}, jdbc_url=#{jdbcUrl}, username=#{username}, password=#{password} WHERE id=#{id}")
    int update(DataSource dataSource);

    @org.apache.ibatis.annotations.Delete("DELETE FROM t_datasource WHERE id=#{id}")
    int delete(Integer id);
}
