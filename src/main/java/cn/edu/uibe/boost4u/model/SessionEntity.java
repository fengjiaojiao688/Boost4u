package cn.edu.uibe.boost4u.model;

import java.time.LocalDateTime;

public class SessionEntity {
    private String sessionId;
    private String apiKey;
    private String brand;
    private String niche;
    private String competitorsJson;
    private String personaContext;
    private String stateJson;
    private LocalDateTime updatedAt;

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }
    public String getNiche() { return niche; }
    public void setNiche(String niche) { this.niche = niche; }
    public String getCompetitorsJson() { return competitorsJson; }
    public void setCompetitorsJson(String competitorsJson) { this.competitorsJson = competitorsJson; }
    public String getPersonaContext() { return personaContext; }
    public void setPersonaContext(String personaContext) { this.personaContext = personaContext; }
    public String getStateJson() { return stateJson; }
    public void setStateJson(String stateJson) { this.stateJson = stateJson; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
