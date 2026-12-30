package com.storepilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storepilot.support.Api;
import com.storepilot.support.FailingRedisConfig;
import com.storepilot.support.TestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 场景 12 补充：storepilot.redis.fallback=strict 时，Redis 不可用不静默降级，
 * 健康检查明确报告降级状态，依赖缓存协调的请求快速失败并返回可读错误（HTTP 503 / 业务码 50300）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"storepilot.redis.fallback=strict"})
@ActiveProfiles("test")
@Import(FailingRedisConfig.class)
@DisplayName("验收测试：Redis 严格模式（不可用时快速失败）")
class RedisStrictTest {

    static {
        TestSupport.resetSchemaIfNeeded();
    }

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("strict 模式：Redis 不可用时健康检查可读、写缓存请求返回 503 明确错误")
    void strictModeFailsFastWithExplicitError() {
        Api api = new Api("http://localhost:" + port, objectMapper);

        Api.Resp health = api.get("/api/v1/health", null);
        assertEquals(200, health.status(), "健康检查应返回 200（数据库正常）: " + health);
        assertNotNull(health.body());
        assertEquals(0, health.code());
        JsonNode data = health.data();
        assertEquals("UP", data.get("status").asText(), "数据库连接正常，整体状态应为 UP: " + data);
        assertTrue(data.get("database").get("ok").asBoolean());
        JsonNode redis = data.get("redis");
        assertFalse(redis.get("ok").asBoolean(), "Redis 应报告不可用: " + redis);
        assertTrue(redis.get("degraded").asBoolean());
        assertEquals("strict", redis.get("fallbackMode").asText());

        // strict 模式下登录需要写登录限流计数（Redis），应快速失败并给出明确提示，而不是 500
        Api.Resp login = api.post("/api/v1/auth/login", null, Map.of("username", "demo_a_admin", "password", "any-password"));
        assertEquals(503, login.status(), "strict 模式应返回 503: " + login);
        assertNotNull(login.body());
        assertEquals(50300, login.code(), "业务码应为 50300: " + login);
        assertTrue(login.message().contains("缓存服务暂不可用"), "错误提示应可读: " + login.message());
    }
}
