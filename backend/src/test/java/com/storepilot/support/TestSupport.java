package com.storepilot.support;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 测试基础设施：在 Spring 上下文创建之前清空并重建 storepilot_test 的 public schema，
 * 使 Flyway 每次从 V1 重新迁移，保证验收测试可重复、互不污染。
 * 安全约束：目标数据库名必须以 _test 结尾，否则直接拒绝执行。
 */
public final class TestSupport {

    private static final AtomicBoolean RESET_DONE = new AtomicBoolean(false);

    private TestSupport() {}

    /** 依次读取：进程环境变量 → .env.local / .env（项目根目录） */
    public static String property(String key, String def) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) return env;
        Map<String, String> file = dotenv();
        String v = file.get(key);
        return v == null || v.isBlank() ? def : v;
    }

    private static Map<String, String> dotenv() {
        Map<String, String> out = new LinkedHashMap<>();
        List<Path> candidates = List.of(Path.of("..", ".env.local"), Path.of("..", ".env"), Path.of(".env.local"), Path.of(".env"));
        for (Path p : candidates) {
            if (!Files.isRegularFile(p)) continue;
            try {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    String t = line.trim();
                    if (t.isEmpty() || t.startsWith("#") || !t.contains("=")) continue;
                    int i = t.indexOf('=');
                    String k = t.substring(0, i).trim();
                    String v = t.substring(i + 1).trim();
                    if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                        v = v.substring(1, v.length() - 1);
                    }
                    out.putIfAbsent(k, v);
                }
            } catch (IOException ignored) {
                // 忽略不可读的 env 文件
            }
        }
        return out;
    }

    /** 在测试类静态初始化块中调用：每个 JVM 仅执行一次（放在 Spring 上下文启动之前） */
    public static void resetSchemaIfNeeded() {
        if (!RESET_DONE.compareAndSet(false, true)) return;
        String raw = property("TEST_DATABASE_URL", "postgresql://postgres:postgres@localhost:5432/storepilot_test").trim();
        if (raw.startsWith("jdbc:")) raw = raw.substring(5);
        URI uri = URI.create(raw.replaceFirst("^postgres://", "postgresql://"));
        String db = uri.getPath() == null ? "" : uri.getPath().replaceFirst("^/", "");
        if (!db.endsWith("_test")) {
            throw new IllegalStateException("拒绝清空非测试数据库 [" + db + "]，TEST_DATABASE_URL 的库名必须以 _test 结尾");
        }
        String userInfo = uri.getUserInfo();
        String urlUser = userInfo == null ? "" : (userInfo.contains(":") ? userInfo.substring(0, userInfo.indexOf(':')) : userInfo);
        String urlPass = userInfo != null && userInfo.contains(":") ? userInfo.substring(userInfo.indexOf(':') + 1) : "";
        String user = property("DB_USERNAME", urlUser);
        String pass = property("DB_PASSWORD", urlPass);
        String host = uri.getHost() == null ? "localhost" : uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : 5432;
        String jdbc = "jdbc:postgresql://" + host + ":" + port + "/" + db;
        try (Connection conn = DriverManager.getConnection(jdbc, user, pass); Statement st = conn.createStatement()) {
            st.execute("DROP SCHEMA IF EXISTS public CASCADE");
            st.execute("CREATE SCHEMA public");
            st.execute("GRANT ALL ON SCHEMA public TO PUBLIC");
        } catch (Exception e) {
            throw new IllegalStateException("重置测试库 " + db + " 失败: " + e.getMessage(), e);
        }
    }
}
