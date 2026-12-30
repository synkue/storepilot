package com.storepilot.common.health;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.redis.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
@RequiredArgsConstructor
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final RedisService redisService;

    @Value("${storepilot.redis.fallback:memory}")
    private String fallback;

    @GetMapping
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        boolean dbOk = false;
        Map<String, Object> db = new LinkedHashMap<>();
        long start = System.currentTimeMillis();
        try {
            String version = jdbcTemplate.queryForObject("select version()", String.class);
            dbOk = true;
            db.put("ok", true);
            db.put("version", version == null ? "" : version.split(",")[0]);
            db.put("latencyMs", System.currentTimeMillis() - start);
        } catch (Exception e) {
            db.put("ok", false);
            db.put("error", "数据库连接失败");
        }
        Map<String, Object> migration = new LinkedHashMap<>();
        try {
            String ver = jdbcTemplate.queryForObject(
                    "select version from flyway_schema_history where success = true order by installed_rank desc limit 1", String.class);
            Integer cnt = jdbcTemplate.queryForObject(
                    "select count(*) from flyway_schema_history where success = true", Integer.class);
            migration.put("version", ver);
            migration.put("applied", cnt);
        } catch (Exception e) {
            migration.put("version", "unknown");
        }
        boolean redisOk = redisService.isAvailable();
        Map<String, Object> redis = new LinkedHashMap<>();
        redis.put("ok", redisOk);
        redis.put("fallbackMode", fallback);
        redis.put("degraded", !redisOk);

        body.put("status", dbOk ? "UP" : "DOWN");
        body.put("database", db);
        body.put("migration", migration);
        body.put("redis", redis);
        body.put("time", LocalDateTime.now().toString());
        return ApiResponse.ok(body);
    }
}
