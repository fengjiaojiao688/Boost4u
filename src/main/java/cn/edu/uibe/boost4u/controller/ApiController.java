package cn.edu.uibe.boost4u.controller;

import cn.edu.uibe.boost4u.service.Boost4uService;
import cn.edu.uibe.boost4u.service.ExportService;
import cn.edu.uibe.boost4u.service.SessionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api")
public class ApiController {
    private final Boost4uService service;
    private final SessionService sessions;
    private final ExportService exports;
    private final ObjectMapper objectMapper;

    public ApiController(Boost4uService service, SessionService sessions, ExportService exports, ObjectMapper objectMapper) {
        this.service = service;
        this.sessions = sessions;
        this.exports = exports;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/session")
    public Map<String, Object> saveConfig(@RequestBody Map<String, Object> data) { return service.saveConfig(data); }

    @GetMapping("/session")
    public Map<String, Object> getConfig(@RequestParam(defaultValue = "default") String session_id) { return service.config(session_id); }

    @PostMapping("/ai/test")
    public Map<String, Object> testAi(@RequestBody Map<String, Object> data) { return service.testAi(data); }

    @PostMapping("/studio/directions")
    public Map<String, Object> directions(@RequestBody Map<String, Object> data) { return Map.of("directions", service.directions(data)); }

    @PostMapping("/studio/titles")
    public Map<String, Object> titles(@RequestBody Map<String, Object> data) { return Map.of("titles", service.titles(data)); }

    @PostMapping("/studio/outline")
    public Map<String, Object> outline(@RequestBody Map<String, Object> data) { return Map.of("outline", service.outline(data)); }

    @PostMapping(value = "/studio/generate-body", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter body(@RequestBody Map<String, Object> data) {
        SseEmitter emitter = new SseEmitter(120_000L);
        CompletableFuture.runAsync(() -> {
            try {
                String text = service.body(data);
                for (String token : text.split("(?<=\\s)|(?=，|。|！|？|\\n)")) {
                    emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(Map.of("token", token))));
                    Thread.sleep(12);
                }
                emitter.send(SseEmitter.event().data("[DONE]"));
                emitter.complete();
            } catch (Exception e) {
                try { emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(Map.of("error", e.getMessage() == null ? "生成失败" : e.getMessage())))); }
                catch (Exception ignored) { }
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }

    @PostMapping("/studio/export-docx")
    public Map<String, Object> exportDocx(@RequestBody Map<String, Object> data) {
        String title = sessions.text(data, "title");
        return Map.of("file", exports.docx(title, sessions.text(data, "markdown")), "filename", (title.isBlank() ? "boost4u-article" : title) + ".docx", "mime", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }

    @PostMapping("/studio/export-pdf")
    public Map<String, Object> exportPdf(@RequestBody Map<String, Object> data) {
        String title = sessions.text(data, "title");
        return Map.of("file", exports.pdf(title, sessions.text(data, "markdown")), "filename", (title.isBlank() ? "boost4u-article" : title) + ".pdf", "mime", "application/pdf");
    }

    @PostMapping("/brand/search-queries")
    public Map<String, Object> searchQueries(@RequestBody Map<String, Object> data) { return service.searchQueries(data); }

    @PostMapping("/brand/run-search")
    public Map<String, Object> runSearch(@RequestBody Map<String, Object> data) { return service.runSearch(data); }

    @PostMapping("/brand/analyze-results")
    public Map<String, Object> analyzeSearch(@RequestBody Map<String, Object> data) { return service.analyzeSearch(data); }

    @PostMapping("/brand/mention-queries")
    public Map<String, Object> mentionQueries(@RequestBody Map<String, Object> data) { return Map.of("queries", service.mentionQueries(data)); }

    @PostMapping("/brand/mention-run")
    public Map<String, Object> mentionRun(@RequestBody Map<String, Object> data) { return Map.of("results", service.mentionRun(data)); }

    @PostMapping("/brand/mention-analyze")
    public Map<String, Object> mentionAnalyze(@RequestBody Map<String, Object> data) { return service.mentionAnalyze(data); }

    @PostMapping("/insight/analyze")
    public Map<String, Object> insight(@RequestBody Map<String, Object> data) { return service.insight(data); }

    @PostMapping("/action/channels")
    public Map<String, Object> channels(@RequestBody Map<String, Object> data) { return service.channels(data); }

    @PostMapping("/action/debate")
    public Map<String, Object> debate(@RequestBody Map<String, Object> data) { return service.debate(data); }
}
