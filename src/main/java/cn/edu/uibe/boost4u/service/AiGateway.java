package cn.edu.uibe.boost4u.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.Set;

@Service
public class AiGateway {
    private static final Logger log = LoggerFactory.getLogger(AiGateway.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String endpoint;
    private final String primaryModel;
    private final String searchModel;
    private final Map<String, String> mentionModels;

    public AiGateway(ObjectMapper objectMapper,
                     @Value("${boost4u.ai.endpoint}") String endpoint,
                     @Value("${boost4u.ai.primary-model}") String primaryModel,
                     @Value("${boost4u.ai.search-model}") String searchModel,
                     @Value("${boost4u.ai.mention-models}") String mentionModelConfig) {
        this.objectMapper = objectMapper;
        this.endpoint = endpoint;
        this.primaryModel = primaryModel;
        this.searchModel = searchModel;
        this.mentionModels = parseModels(mentionModelConfig);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .build();
    }

    public boolean isDemo(String apiKey) {
        return apiKey == null || apiKey.isBlank() || "demo".equalsIgnoreCase(apiKey.trim());
    }

    public String primaryModel() {
        return primaryModel;
    }

    public String searchModel() {
        return searchModel;
    }

    public Map<String, String> mentionModels() {
        return mentionModels;
    }

    public String primaryText(String apiKey, String prompt) {
        return call(apiKey, primaryModel, prompt, false, false).content();
    }

    public JsonNode primaryJson(String apiKey, String prompt) {
        String content = primaryText(apiKey, prompt);
        try {
            return parseJson(content);
        } catch (AiCallException firstError) {
            log.warn("Primary model returned malformed JSON; requesting one repair. preview={}", safe(content));
            String repairPrompt = """
                    你是严格的 JSON 修复器。请将下面的模型输出修复为一个语法正确、信息完整的 JSON。
                    不要解释，不要使用 Markdown 代码块，不要增加原文没有要求的字段，只返回 JSON。
                    若原文末尾被截断，请根据已有结构补全必要的闭合括号和字段值。

                    待修复内容：
                    """ + content;
            try {
                String repaired = call(apiKey, primaryModel, repairPrompt, false, false, 8192).content();
                return parseJson(repaired);
            } catch (AiCallException secondError) {
                log.warn("Primary model JSON repair failed. originalError={} repairError={}",
                        firstError.getMessage(), secondError.getMessage());
                throw new AiCallException("模型返回的 JSON 连续两次无法解析，请重新执行智能分析", secondError);
            }
        }
    }

    public AiResponse search(String apiKey, String prompt) {
        return call(apiKey, searchModel, prompt, true, false);
    }

    public AiResponse queryModel(String apiKey, String model, String prompt) {
        return call(apiKey, model, prompt, false, false);
    }

    public Map<String, Object> testConnection(String apiKey) {
        if (isDemo(apiKey)) {
            return Map.of("ok", true, "mode", "demo", "model", primaryModel,
                    "message", "Demo 模式已启用，不会产生外部模型调用");
        }
        AiResponse response = call(apiKey, primaryModel, "只回复：连接成功", false, false, 16);
        return Map.of("ok", true, "mode", "live", "model", response.model(),
                "latency_ms", response.latencyMs(), "message", response.content());
    }

    public AiResponse call(String apiKey, String model, String prompt,
                           boolean enableSearch, boolean enableThinking) {
        return call(apiKey, model, prompt, enableSearch, enableThinking, 4096);
    }

    private AiResponse call(String apiKey, String model, String prompt,
                            boolean enableSearch, boolean enableThinking, int maxTokens) {
        if (isDemo(apiKey)) {
            throw new AiCallException("当前为 Demo 模式，没有发起真实大模型请求");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("messages", List.of(Map.of("role", "user", "content", prompt)));
        payload.put("temperature", 0.4);
        payload.put("max_tokens", maxTokens);
        payload.put("enable_thinking", enableThinking);
        if (enableSearch) payload.put("enable_search", true);

        long started = System.nanoTime();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(120))
                    .header("Authorization", "Bearer " + apiKey.trim())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            long latency = Duration.ofNanos(System.nanoTime() - started).toMillis();

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String providerMessage = providerMessage(response.body());
                log.warn("AI call failed model={} status={} latencyMs={} message={}",
                        model, response.statusCode(), latency, providerMessage);
                throw new AiCallException("模型调用失败（" + response.statusCode() + "）：" + providerMessage);
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode message = root.path("choices").path(0).path("message");
            String content = message.path("content").asText("");
            if (content.isBlank()) content = message.path("reasoning_content").asText("");
            if (content.isBlank()) throw new AiCallException("模型返回成功，但响应中没有可用文本");

            log.info("AI call completed model={} latencyMs={} promptChars={} outputChars={}",
                    model, latency, prompt.length(), content.length());
            return new AiResponse(model, content, root, latency);
        } catch (AiCallException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiCallException("模型调用被中断", e);
        } catch (Exception e) {
            log.warn("AI call exception model={} type={} message={}",
                    model, e.getClass().getSimpleName(), e.getMessage());
            throw new AiCallException("无法连接 AI 服务：" + safe(e.getMessage()), e);
        }
    }

    public JsonNode parseJson(String content) {
        if (content == null || content.isBlank()) {
            throw new AiCallException("模型没有返回有效 JSON");
        }

        String normalized = content.replace("\uFEFF", "").trim();
        Set<String> candidates = new LinkedHashSet<>();
        candidates.add(normalized);
        candidates.addAll(fencedCandidates(normalized));
        candidates.addAll(balancedJsonCandidates(normalized));

        Exception lastError = null;
        for (String candidate : candidates) {
            for (String variant : List.of(candidate, removeTrailingCommas(candidate))) {
                try {
                    JsonNode node = objectMapper.readTree(variant);
                    if (node != null && (node.isObject() || node.isArray())) return node;
                } catch (Exception e) {
                    lastError = e;
                }
            }
        }
        if (candidates.size() == 1 && !normalized.startsWith("{") && !normalized.startsWith("[")) {
            throw new AiCallException("模型没有返回有效 JSON", lastError);
        }
        throw new AiCallException("模型返回的 JSON 无法解析", lastError);
    }

    private List<String> fencedCandidates(String content) {
        List<String> candidates = new ArrayList<>();
        int cursor = 0;
        while (true) {
            int start = content.indexOf("```", cursor);
            if (start < 0) break;
            int bodyStart = start + 3;
            int end = content.indexOf("```", bodyStart);
            if (end < 0) break;
            String fenced = content.substring(bodyStart, end).trim();
            int lineBreak = fenced.indexOf('\n');
            if (lineBreak >= 0) {
                String language = fenced.substring(0, lineBreak).trim();
                if (language.equalsIgnoreCase("json")) fenced = fenced.substring(lineBreak + 1).trim();
            }
            if (!fenced.isBlank()) candidates.add(fenced);
            cursor = end + 3;
        }
        return candidates;
    }

    private List<String> balancedJsonCandidates(String content) {
        List<String> candidates = new ArrayList<>();
        for (int start = 0; start < content.length(); start++) {
            char first = content.charAt(start);
            if (first != '{' && first != '[') continue;
            int end = balancedJsonEnd(content, start);
            if (end < 0) break;
            candidates.add(content.substring(start, end + 1).trim());
            start = end;
        }
        return candidates;
    }

    private int balancedJsonEnd(String content, int start) {
        ArrayDeque<Character> stack = new ArrayDeque<>();
        boolean inString = false;
        boolean escaped = false;
        for (int index = start; index < content.length(); index++) {
            char current = content.charAt(index);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == '"') {
                    inString = false;
                }
                continue;
            }
            if (current == '"') {
                inString = true;
            } else if (current == '{' || current == '[') {
                stack.push(current);
            } else if (current == '}' || current == ']') {
                if (stack.isEmpty()) return -1;
                char expected = current == '}' ? '{' : '[';
                if (stack.pop() != expected) return -1;
                if (stack.isEmpty()) return index;
            }
        }
        return -1;
    }

    private String removeTrailingCommas(String content) {
        return content.replaceAll(",\\s*([}\\]])", "$1");
    }

    private Map<String, String> parseModels(String config) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String item : config.split(",")) {
            String[] parts = item.trim().split(":", 2);
            if (parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()) {
                result.put(parts[0].trim(), parts[1].trim());
            }
        }
        if (result.isEmpty()) throw new IllegalArgumentException("boost4u.ai.mention-models 未配置");
        return Collections.unmodifiableMap(result);
    }

    private String providerMessage(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            String message = root.path("error").path("message").asText("");
            if (message.isBlank()) message = root.path("message").asText("");
            return message.isBlank() ? "服务商未返回错误说明" : safe(message);
        } catch (Exception ignored) {
            return safe(body);
        }
    }

    private String safe(String text) {
        if (text == null || text.isBlank()) return "未知错误";
        String oneLine = text.replaceAll("[\\r\\n]+", " ").trim();
        return oneLine.length() > 240 ? oneLine.substring(0, 240) + "..." : oneLine;
    }

    public record AiResponse(String model, String content, JsonNode raw, long latencyMs) {}

    public static class AiCallException extends RuntimeException {
        public AiCallException(String message) { super(message); }
        public AiCallException(String message, Throwable cause) { super(message, cause); }
    }
}
