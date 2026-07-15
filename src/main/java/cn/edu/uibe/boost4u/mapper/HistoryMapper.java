package cn.edu.uibe.boost4u.mapper;

import cn.edu.uibe.boost4u.model.HistoryEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface HistoryMapper {
    @Insert("insert into boost4u_history(session_id, module_name, title, summary_json) values(#{sessionId}, #{moduleName}, #{title}, #{summaryJson})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(HistoryEntity entity);

    @Select("select id, session_id, module_name, title, summary_json, created_at from boost4u_history where session_id=#{sessionId} order by created_at desc limit 30")
    List<HistoryEntity> findRecent(String sessionId);
}
