package com.data.bridge.mapper;

import com.data.bridge.entity.SyncTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import java.util.List;

@Mapper
public interface SyncTaskMapper {

    @Select("SELECT * FROM t_sync_task")
    List<SyncTask> findAll();

    @Insert("INSERT INTO t_sync_task(task_name, source_ds_id, source_table, target_ds_id, target_table, sync_mode, pk_column, fetch_size, status) " +
            "VALUES(#{taskName}, #{sourceDsId}, #{sourceTable}, #{targetDsId}, #{targetTable}, #{syncMode}, #{pkColumn}, #{fetchSize}, #{status})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SyncTask syncTask);

    @org.apache.ibatis.annotations.Update("UPDATE t_sync_task SET task_name=#{taskName}, source_ds_id=#{sourceDsId}, " +
               "target_ds_id=#{targetDsId}, fetch_size=#{fetchSize} WHERE id=#{id}")
    int update(SyncTask syncTask);

    @org.apache.ibatis.annotations.Delete("DELETE FROM t_sync_task WHERE id=#{id}")
    int delete(Integer id);

    @org.apache.ibatis.annotations.Delete("DELETE FROM t_sync_task WHERE source_ds_id=#{dsId} OR target_ds_id=#{dsId}")
    int deleteByDataSourceId(Integer dsId);
}
