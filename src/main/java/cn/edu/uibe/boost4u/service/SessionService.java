package cn.edu.uibe.boost4u.service;

import cn.edu.uibe.boost4u.mapper.SessionMapper;
import cn.edu.uibe.boost4u.model.SessionEntity;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SessionService {
    private final SessionMapper mapper;
    private final ObjectMapper objectMapper;

    public SessionService(SessionMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    public synchronized SessionEntity get(String rawId) {
        String id = normalize(rawId);
        SessionEntity entity = mapper.findById(id);
        if (entity != null) return entity;
        entity = new SessionEntity();
        entity.setSessionId(id);
        entity.setApiKey("");
        entity.setBrand("小米");
        entity.setNiche("手机");
        entity.setCompetitorsJson(json(List.of("三星", "苹果")));
        entity.setPersonaContext("");
        entity.setStateJson("{}");
        mapper.insert(entity);
        return entity;
    }

    public Map<String, Object> saveConfig(Map<String, Object> data) {
        SessionEntity entity = get(text(data, "session_id"));
        if (data.containsKey("api_key")) entity.setApiKey(text(data, "api_key"));
        if (data.containsKey("brand")) entity.setBrand(text(data, "brand"));
        if (data.containsKey("niche")) entity.setNiche(text(data, "niche"));
        if (data.containsKey("persona_context")) entity.setPersonaContext(text(data, "persona_context"));
        if (data.containsKey("competitors")) entity.setCompetitorsJson(json(asStringList(data.get("competitors"))));
        mapper.update(entity);
        return Map.of("ok", true, "session_id", entity.getSessionId());
    }

    public Map<String, Object> response(String rawId) {
        SessionEntity entity = get(rawId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("session_id", entity.getSessionId());
        String key = entity.getApiKey() == null ? "" : entity.getApiKey();
        result.put("api_key", key.isBlank() ? "" : "***" + key.substring(Math.max(0, key.length() - 4)));
        result.put("brand", entity.getBrand());
        result.put("niche", entity.getNiche());
        result.put("competitors", competitors(entity));
        result.put("demo_mode", isDemo(entity));
        return result;
    }

    public List<String> competitors(SessionEntity entity) {
        try {
            return objectMapper.readValue(entity.getCompetitorsJson() == null ? "[]" : entity.getCompetitorsJson(), new TypeReference<>() {});
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    public boolean isDemo(SessionEntity entity) {
        return entity.getApiKey() == null || entity.getApiKey().isBlank() || "demo".equalsIgnoreCase(entity.getApiKey());
    }

    public Map<String, Object> state(SessionEntity entity) {
        try {
            return objectMapper.readValue(entity.getStateJson() == null ? "{}" : entity.getStateJson(), new TypeReference<>() {});
        } catch (Exception ignored) {
            return new LinkedHashMap<>();
        }
    }

    public void putState(SessionEntity entity, String key, Object value) {
        Map<String, Object> state = state(entity);
        state.put(key, value);
        entity.setStateJson(json(state));
        mapper.update(entity);
    }

    public String text(Map<String, Object> data, String key) {
        Object value = data == null ? null : data.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    public List<String> asStringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).filter(s -> !s.isBlank()).toList();
        }
        if (value == null) return new ArrayList<>();
        return List.of(String.valueOf(value).split("[,，]"));
    }

    public String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (JsonProcessingException e) { return "{}"; }
    }

    private String normalize(String rawId) {
        if (rawId == null || rawId.isBlank()) return "default";
        return rawId.length() > 80 ? rawId.substring(0, 80) : rawId;
    }
}
