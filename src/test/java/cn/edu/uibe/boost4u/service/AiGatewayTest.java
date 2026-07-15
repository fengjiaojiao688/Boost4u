package cn.edu.uibe.boost4u.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiGatewayTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void routesPrimaryAndSearchRequestsThroughConfiguredModels() throws Exception {
        AtomicReference<JsonNode> lastRequest = new AtomicReference<>();
        server = server(exchange -> {
            lastRequest.set(objectMapper.readTree(exchange.getRequestBody()));
            json(exchange, 200, "{\"choices\":[{\"message\":{\"content\":\"{\\\"ok\\\":true}\"}}]}");
        });
        AiGateway gateway = gateway();

        JsonNode primary = gateway.primaryJson("sk-test", "hello");
        assertTrue(primary.path("ok").asBoolean());
        assertEquals("deepseek-v3.2", lastRequest.get().path("model").asText());
        assertTrue(!lastRequest.get().path("enable_search").asBoolean());

        gateway.search("sk-test", "latest information");
        assertEquals("qwen-plus", lastRequest.get().path("model").asText());
        assertTrue(lastRequest.get().path("enable_search").asBoolean());
    }

    @Test
    void exposesProviderErrorsInsteadOfSilentlyFallingBack() throws Exception {
        server = server(exchange -> json(exchange, 401,
                "{\"error\":{\"message\":\"invalid api key\"}}"));
        AiGateway.AiCallException error = assertThrows(AiGateway.AiCallException.class,
                () -> gateway().primaryText("sk-invalid", "hello"));
        assertTrue(error.getMessage().contains("401"));
        assertTrue(error.getMessage().contains("invalid api key"));
    }

    @Test
    void keepsDemoModeExplicit() {
        AiGateway gateway = new AiGateway(objectMapper,
                "http://127.0.0.1:1/chat/completions", "deepseek-v3.2", "qwen-plus",
                "GLM:glm-5.1,DeepSeek:deepseek-v3.2,Qwen:qwen-plus,Kimi:kimi-k2.5");
        assertEquals("demo", gateway.testConnection("demo").get("mode"));
        assertThrows(AiGateway.AiCallException.class,
                () -> gateway.primaryText("demo", "must not call network"));
    }

    @Test
    void parsesJsonFromMarkdownAndIgnoresEarlierInvalidBrackets() {
        AiGateway gateway = new AiGateway(objectMapper,
                "http://127.0.0.1:1/chat/completions", "deepseek-v3.2", "qwen-plus",
                "GLM:glm-5.1,DeepSeek:deepseek-v3.2,Qwen:qwen-plus,Kimi:kimi-k2.5");

        JsonNode node = gateway.parseJson("分析字段示例 {id...}，实际结果如下：\n```json\n"
                + "[{\"id\":1,\"brands_found\":[\"Boost4u\"],}]\n```\n分析结束");

        assertTrue(node.isArray());
        assertEquals("Boost4u", node.path(0).path("brands_found").path(0).asText());
    }

    @Test
    void repairsMalformedPrimaryJsonOnce() throws Exception {
        AtomicReference<Integer> calls = new AtomicReference<>(0);
        server = server(exchange -> {
            int call = calls.getAndSet(calls.get() + 1);
            String content = call == 0 ? "[{\"id\":1" : "[{\"id\":1}]";
            json(exchange, 200, objectMapper.writeValueAsString(
                    objectMapper.createObjectNode().set("choices", objectMapper.createArrayNode().add(
                            objectMapper.createObjectNode().set("message",
                                    objectMapper.createObjectNode().put("content", content))))));
        });

        JsonNode node = gateway().primaryJson("sk-test", "return json");

        assertEquals(2, calls.get());
        assertEquals(1, node.path(0).path("id").asInt());
    }

    private AiGateway gateway() {
        return new AiGateway(objectMapper,
                "http://127.0.0.1:" + server.getAddress().getPort() + "/chat/completions",
                "deepseek-v3.2", "qwen-plus",
                "GLM:glm-5.1,DeepSeek:deepseek-v3.2,Qwen:qwen-plus,Kimi:kimi-k2.5");
    }

    private HttpServer server(Handler handler) throws IOException {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/chat/completions", exchange -> {
            try { handler.handle(exchange); }
            finally { exchange.close(); }
        });
        httpServer.start();
        return httpServer;
    }

    private void json(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @FunctionalInterface
    private interface Handler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
