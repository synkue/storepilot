package com.storepilot.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** 验收测试用的极简 HTTP 客户端（走真实 HTTP 栈，覆盖过滤器链、鉴权、序列化与异常处理） */
public class Api {

    private final String baseUrl;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public Api(String baseUrl, ObjectMapper mapper) {
        this.baseUrl = baseUrl;
        this.mapper = mapper;
    }

    public record Resp(int status, JsonNode body, String raw) {
        public JsonNode data() {
            return body == null ? null : body.get("data");
        }

        public String message() {
            return body == null ? raw : body.path("message").asText("");
        }

        public int code() {
            return body == null ? -1 : body.path("code").asInt(-1);
        }

        @Override
        public String toString() {
            String r = raw == null ? "" : raw;
            if (r.length() > 600) r = r.substring(0, 600) + "...";
            return "HTTP " + status + " " + r;
        }
    }

    public Resp get(String path, String token) {
        return send("GET", path, token, null);
    }

    public Resp post(String path, String token, Object body) {
        return send("POST", path, token, body);
    }

    public Resp put(String path, String token, Object body) {
        return send("PUT", path, token, body);
    }

    public Resp patch(String path, String token, Object body) {
        return send("PATCH", path, token, body);
    }

    public Resp delete(String path, String token) {
        return send("DELETE", path, token, null);
    }

    public Resp send(String method, String path, String token, Object body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(90));
            if (token != null) b.header("Authorization", "Bearer " + token);
            if ("GET".equals(method) || "DELETE".equals(method)) {
                b.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                String json = body == null ? "" : (body instanceof String s ? s : mapper.writeValueAsString(body));
                b.header("Content-Type", "application/json");
                b.method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
            }
            HttpResponse<String> resp = client.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String raw = resp.body();
            JsonNode node = null;
            if (raw != null && raw.trim().startsWith("{")) {
                try {
                    node = mapper.readTree(raw);
                } catch (Exception ignored) {
                    node = null;
                }
            }
            return new Resp(resp.statusCode(), node, raw);
        } catch (Exception e) {
            throw new IllegalStateException("HTTP " + method + " " + path + " 调用失败: " + e.getMessage(), e);
        }
    }
}
