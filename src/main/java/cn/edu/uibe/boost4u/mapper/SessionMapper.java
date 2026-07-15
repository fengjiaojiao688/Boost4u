package cn.edu.uibe.boost4u.mapper;

import cn.edu.uibe.boost4u.model.SessionEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SessionMapper {
    @Select("select session_id, api_key, brand, niche, competitors_json, persona_context, state_json, updated_at from boost4u_session where session_id = #{sessionId}")
    SessionEntity findById(String sessionId);

    @Insert("insert into boost4u_session(session_id, api_key, brand, niche, competitors_json, persona_context, state_json) values(#{sessionId}, #{apiKey}, #{brand}, #{niche}, #{competitorsJson}, #{personaContext}, #{stateJson})")
    int insert(SessionEntity entity);

    @Update("update boost4u_session set api_key=#{apiKey}, brand=#{brand}, niche=#{niche}, competitors_json=#{competitorsJson}, persona_context=#{personaContext}, state_json=#{stateJson}, updated_at=current_timestamp where session_id=#{sessionId}")
    int update(SessionEntity entity);
}
