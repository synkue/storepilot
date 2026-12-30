package com.storepilot.common.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.net.URI;

/**
 * 从标准 DATABASE_URL（postgresql://user:pass@host:port/db?params）构建数据源。
 * 兼容已带 jdbc: 前缀的 URL；支持用 DB_USERNAME / DB_PASSWORD 覆盖 URL 中的凭据。
 */
@Configuration
public class DataSourceConfig {

    @Value("${storepilot.db.url}")
    private String rawUrl;

    @Value("${DB_USERNAME:}")
    private String overrideUser;

    @Value("${DB_PASSWORD:}")
    private String overridePassword;

    @Bean
    public DataSource dataSource() {
        String url = rawUrl == null ? "" : rawUrl.trim();
        if (url.startsWith("jdbc:")) {
            url = url.substring(5);
        }
        if (!url.startsWith("postgresql://") && !url.startsWith("postgres://")) {
            throw new IllegalStateException("DATABASE_URL 必须以 postgresql:// 开头，当前值无法解析");
        }
        URI uri = URI.create(url.replaceFirst("^postgres://", "postgresql://"));
        String userInfo = uri.getUserInfo();
        String user = overrideUser != null && !overrideUser.isBlank() ? overrideUser
                : (userInfo != null && userInfo.contains(":") ? userInfo.substring(0, userInfo.indexOf(':')) : userInfo);
        String pass = overridePassword != null && !overridePassword.isBlank() ? overridePassword
                : (userInfo != null && userInfo.contains(":") ? userInfo.substring(userInfo.indexOf(':') + 1) : "");
        String host = uri.getHost() == null ? "localhost" : uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : 5432;
        String db = uri.getPath() == null ? "" : uri.getPath().replaceFirst("^/", "");
        if (user == null || user.isBlank() || db.isBlank()) {
            throw new IllegalStateException("DATABASE_URL 缺少用户名或数据库名");
        }
        String jdbcUrl = "jdbc:postgresql://" + host + ":" + port + "/" + db;
        if (uri.getQuery() != null && !uri.getQuery().isBlank()) {
            String params = java.util.Arrays.stream(uri.getQuery().split("&"))
                    .filter(p -> !p.startsWith("schema="))
                    .reduce((a, b) -> a + "&" + b).orElse("");
            if (!params.isBlank()) {
                jdbcUrl += "?" + params;
            }
        }
        HikariConfig cfg = new HikariConfig();
        // stringtype=unspecified：允许把 JSON 字符串直接写入 jsonb 列（配合 Flyway 定义的 jsonb 字段）
        cfg.setJdbcUrl(jdbcUrl + (jdbcUrl.contains("?") ? "&" : "?") + "stringtype=unspecified");
        cfg.setUsername(user);
        cfg.setPassword(pass);
        cfg.setDriverClassName("org.postgresql.Driver");
        cfg.setMaximumPoolSize(20);
        cfg.setMinimumIdle(2);
        cfg.setConnectionTimeout(5000);
        cfg.setPoolName("storepilot-pool");
        cfg.setConnectionTestQuery("SELECT 1");
        return new HikariDataSource(cfg);
    }
}
