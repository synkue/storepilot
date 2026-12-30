package com.storepilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storepilot.seed.SeedService;
import com.storepilot.support.Api;
import com.storepilot.support.FailingRedisConfig;
import com.storepilot.support.TestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * StorePilot 验收测试：覆盖 12 个核心验收场景（真实 HTTP + 真实 PostgreSQL 测试库 storepilot_test）。
 *
 * 测试隔离与数据准备：
 * - 类加载时（Spring 上下文启动之前）清空并重建 storepilot_test 的 public schema，由 Flyway 从 V1 重新迁移；
 * - 启动后调用 SeedService 初始化演示数据（demo_a / demo_b / 平台管理员）；
 * - Redis 使用始终失败的测试替身（FailingRedisConfig）+ fallback=memory，所有场景都在 Redis 不可用条件下运行，
 *   同时验证了降级能力；Redis strict 模式由 RedisStrictTest 单独验证。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(FailingRedisConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("验收测试（12 个核心场景）")
class AcceptanceTest {

    static {
        // 必须在 Spring 上下文创建（Flyway 迁移）之前重置测试库
        TestSupport.resetSchemaIfNeeded();
    }

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SeedService seedService;
    @Autowired
    private Environment env;

    private Api api;
    private String demoPwd;
    private String platformPwd;

    private Session adminA;
    private Session adminB;
    private Session cashier1;
    private Session cashier2;
    private Session keeper;
    private Session manager;
    private Session buyer;
    private Session platformAdmin;

    private Long tenantA;
    private Long tenantB;
    private Long store1;
    private Long store2;
    private Long wh1;
    private Long wh2;
    private Long supplierId;

    private static final AtomicInteger BARCODE_SEQ = new AtomicInteger(100000001);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private record Session(String token, JsonNode user) {
        Long userId() {
            return user.get("id").asLong();
        }
    }

    private record Product(Long spuId, Long skuId, String skuCode, String barcode) {}

    // ==================== 初始化 ====================

    @BeforeAll
    void initAll() {
        api = new Api("http://localhost:" + port, objectMapper);
        demoPwd = env.getProperty("SEED_DEMO_PASSWORD", "Store@2026");
        platformPwd = env.getProperty("SEED_ADMIN_PASSWORD", "Admin@2026");

        Integer tenants = jdbc.queryForObject("select count(*) from tnt_tenant", Integer.class);
        if (tenants == null || tenants == 0) {
            seedService.seedAll();
        }

        adminA = login("demo_a_admin", demoPwd);
        adminB = login("demo_b_admin", demoPwd);
        cashier1 = login("demo_a_cashier1", demoPwd);
        cashier2 = login("demo_a_cashier2", demoPwd);
        keeper = login("demo_a_keeper", demoPwd);
        manager = login("demo_a_manager", demoPwd);
        buyer = login("demo_a_buyer", demoPwd);
        platformAdmin = login("admin", platformPwd);

        tenantA = adminA.user().get("tenantId").asLong();
        tenantB = adminB.user().get("tenantId").asLong();

        JsonNode stores = ok(api.get("/api/v1/stores?pageSize=50", adminA.token));
        assertEquals(2, stores.get("total").asInt(), "演示租户应初始化 2 家门店: " + stores);
        for (JsonNode st : stores.get("items")) {
            String name = st.get("name").asText();
            if (name.contains("总店")) {
                store1 = st.get("id").asLong();
                wh1 = storeWarehouseId(st);
            } else if (name.contains("万达")) {
                store2 = st.get("id").asLong();
                wh2 = storeWarehouseId(st);
            }
        }
        assertNotNull(store1, "未找到总店");
        assertNotNull(store2, "未找到万达店");
        assertNotNull(wh1, "未找到总店仓库");
        assertNotNull(wh2, "未找到万达店仓库");
    }

    private Long storeWarehouseId(JsonNode store) {
        JsonNode whs = store.get("warehouses");
        assertNotNull(whs, "门店缺少仓库信息: " + store);
        for (JsonNode wh : whs) {
            if ("store".equals(wh.get("type").asText()) && "active".equals(wh.get("status").asText())) {
                return wh.get("id").asLong();
            }
        }
        return whs.get(0).get("id").asLong();
    }

    // ==================== 场景 1：登录 / 权限 / 禁用 / 会话失效 ====================

    @Test
    @Order(1)
    @DisplayName("场景1：登录、权限校验、禁用账号、重置/修改密码后旧会话失效、登录失败锁定")
    void s01_authPermissionAndSession() {
        // 1.1 登录后 /auth/me 返回完整权限与门店
        JsonNode me = ok(api.get("/api/v1/auth/me", adminA.token));
        assertEquals("demo_a_admin", me.get("username").asText());
        assertFalse(me.get("platformAdmin").asBoolean());
        assertTrue(me.get("roleNames").asText().contains("租户管理员"), "roleNames=" + me.get("roleNames"));
        assertEquals("all", me.get("dataScope").asText());
        assertEquals(2, me.get("stores").size());
        List<String> perms = new ArrayList<>();
        me.get("permissions").forEach(p -> perms.add(p.asText()));
        assertTrue(perms.contains("report:view") && perms.contains("inventory:approve") && perms.contains("sale:refund"),
                "租户管理员应拥有完整权限点: " + perms);

        // 1.2 未登录 / 伪造令牌 → 401
        Api.Resp noToken = api.get("/api/v1/auth/me", null);
        expectError(noToken, 401, "未登录");
        assertEquals(40100, noToken.code());
        expectError(api.get("/api/v1/auth/me", "not-a-real-token"), 401, null);

        // 1.3 越权 → 403（功能权限、平台/租户边界）
        Api.Resp noReport = api.get("/api/v1/reports/sales", cashier1.token);
        expectError(noReport, 403, "需要权限：report:view");
        expectError(api.get("/api/v1/staff/users", cashier1.token), 403, "需要权限：staff:view");
        expectError(api.get("/api/v1/platform/dashboard", adminA.token), 403, "仅平台运营管理员");
        expectError(api.get("/api/v1/dashboard", platformAdmin.token), 403, "平台管理员不能直接访问租户业务接口");

        // 平台管理员正常访问平台接口
        JsonNode pd = ok(api.get("/api/v1/platform/dashboard", platformAdmin.token));
        assertTrue(pd.get("totalTenants").asLong() >= 2, "平台看板租户数异常: " + pd);
        assertTrue(pd.get("totalPlans").asLong() >= 3, "平台看板套餐数异常: " + pd);

        // 1.4 准备：新建测试员工（收银员角色，授权总店）
        JsonNode roles = ok(api.get("/api/v1/staff/roles", adminA.token));
        long cashierRoleId = -1;
        for (JsonNode r : roles) {
            if ("cashier".equals(r.get("code").asText())) cashierRoleId = r.get("id").asLong();
        }
        assertTrue(cashierRoleId > 0, "未找到收银员角色");

        JsonNode created = ok(api.post("/api/v1/staff/users", adminA.token, m(
                "username", "it_sess_user", "name", "会话测试员", "phone", "13900000001", "email", "it_sess_user@test.local",
                "password", "Sess@12345", "roleIds", List.of(cashierRoleId), "storeIds", List.of(store1),
                "defaultStoreId", store1, "remark", "自动化测试")));
        long sessUserId = jdbc.queryForObject("select id from sys_user where username = 'it_sess_user'", Long.class);
        assertNotNull(sessUserId, "新建员工失败: " + created);

        // 错误密码 → 422 并提示剩余次数
        Api.Resp wrong = api.post("/api/v1/auth/login", null, m("username", "it_sess_user", "password", "WrongPass@1"));
        expectError(wrong, 422, "用户名或密码错误（还可尝试 4 次）");

        // 正确密码登录成功
        Session sess = login("it_sess_user", "Sess@12345");
        assertEquals(200, api.get("/api/v1/auth/me", sess.token()).status());

        // 1.5 禁用账号 → 旧会话立即失效；禁用期间无法登录
        assertEquals(200, api.patch("/api/v1/staff/users/" + sessUserId + "/status", adminA.token, m("status", "disabled")).status());
        expectError(api.get("/api/v1/auth/me", sess.token()), 401, "未登录或登录已失效");
        Api.Resp disabledLogin = api.post("/api/v1/auth/login", null, m("username", "it_sess_user", "password", "Sess@12345"));
        expectError(disabledLogin, 403, "账号已被禁用");

        // 1.6 重新启用后可登录
        assertEquals(200, api.patch("/api/v1/staff/users/" + sessUserId + "/status", adminA.token, m("status", "active")).status());
        Session sess2 = login("it_sess_user", "Sess@12345");
        assertEquals(200, api.get("/api/v1/auth/me", sess2.token()).status());

        // 1.7 重置密码 → 旧会话失效；旧密码不可登录，新密码可登录
        JsonNode reset = ok(api.post("/api/v1/staff/users/" + sessUserId + "/reset-password", adminA.token, m("newPassword", "NewPass@1234")));
        assertNotNull(reset);
        expectError(api.get("/api/v1/auth/me", sess2.token()), 401, "未登录或登录已失效");
        expectError(api.post("/api/v1/auth/login", null, m("username", "it_sess_user", "password", "Sess@12345")), 422, "用户名或密码错误");
        Session sess3 = login("it_sess_user", "NewPass@1234");
        assertTrue(ok(api.get("/api/v1/auth/me", sess3.token())).get("mustChangePassword").asBoolean());

        // 1.8 用户自行修改密码 → 再次使旧令牌失效，返回新令牌
        JsonNode changed = ok(api.post("/api/v1/auth/change-password", sess3.token(), m(
                "oldPassword", "NewPass@1234", "newPassword", "NewerPass@1234")));
        String newToken = changed.get("token").asText();
        expectError(api.get("/api/v1/auth/me", sess3.token()), 401, "未登录或登录已失效");
        JsonNode meFresh = ok(api.get("/api/v1/auth/me", newToken));
        assertFalse(meFresh.get("mustChangePassword").asBoolean());
        // 旧密码无法再登录，新密码可以
        expectError(api.post("/api/v1/auth/login", null, m("username", "it_sess_user", "password", "NewPass@1234")), 422, "用户名或密码错误");
        assertEquals(200, api.post("/api/v1/auth/login", null, m("username", "it_sess_user", "password", "NewerPass@1234")).status());

        // 1.9 连续 5 次密码错误锁定账号
        ok(api.post("/api/v1/staff/users", adminA.token, m(
                "username", "it_lock_user", "name", "锁定测试员", "phone", "13900000002",
                "password", "Lock@12345", "roleIds", List.of(cashierRoleId), "storeIds", List.of(store1),
                "defaultStoreId", store1, "remark", "自动化测试")));
        for (int i = 1; i <= 4; i++) {
            Api.Resp r = api.post("/api/v1/auth/login", null, m("username", "it_lock_user", "password", "Bad@Pass" + i + "x"));
            expectError(r, 422, "还可尝试 " + (5 - i) + " 次");
        }
        Api.Resp fifth = api.post("/api/v1/auth/login", null, m("username", "it_lock_user", "password", "Bad@Pass5x"));
        expectError(fifth, 422, "账号已锁定");
        Api.Resp locked = api.post("/api/v1/auth/login", null, m("username", "it_lock_user", "password", "Lock@12345"));
        expectError(locked, 422, "已锁定");
    }

    // ==================== 场景 2：多租户隔离 ====================

    @Test
    @Order(2)
    @DisplayName("场景2：租户数据严格隔离（订单/商品/门店/会员/跨租户门店访问）")
    void s02_tenantIsolation() {
        // 租户 A 使用演示商品下一笔订单
        Long skuA = jdbc.queryForObject("select id from prod_sku where tenant_id = ? and code = 'SK001'", Long.class, tenantA);
        Long spuA = jdbc.queryForObject("select spu_id from prod_sku where id = ?", Long.class, skuA);
        JsonNode orderA = buy(adminA, store1, skuA, "1", null);
        long orderAId = orderA.get("id").asLong();
        String orderANo = orderA.get("orderNo").asText();
        assertTrue(orderANo.startsWith("SO"), "订单号格式异常: " + orderANo);

        // 租户 B 读租户 A 的订单 → 404
        expectError(api.get("/api/v1/sales/orders/" + orderAId, adminB.token), 404, "订单不存在");
        // 租户 B 的订单列表不包含租户 A 的订单
        JsonNode listB = ok(api.get("/api/v1/sales/orders?keyword=" + orderANo + "&pageSize=50", adminB.token));
        assertEquals(0, listB.get("total").asInt(), "租户 B 不应查到租户 A 的订单: " + listB);
        // 租户 B 订单列表里所有订单属于租户 B
        JsonNode allOrdersB = ok(api.get("/api/v1/sales/orders?pageSize=100", adminB.token));
        for (JsonNode o : allOrdersB.get("items")) {
            assertTrue(memberOfTenant("sale_order", o.get("id").asLong(), tenantB), "租户 B 列表出现非本租户订单");
        }

        // 租户 B 读/删租户 A 的商品 → 404
        expectError(api.get("/api/v1/products/spus/" + spuA, adminB.token), 404, "商品不存在");
        expectError(api.delete("/api/v1/products/spus/" + spuA, adminB.token), 404, "商品不存在");
        // 租户 B 的商品列表不包含租户 A 的商品
        JsonNode spusB = ok(api.get("/api/v1/products/spus?pageSize=100", adminB.token));
        for (JsonNode spu : spusB.get("items")) {
            assertTrue(spu.get("id").asLong() != spuA, "租户 B 商品列表出现租户 A 的商品");
        }

        // 租户 B 的门店列表只包含本租户门店
        JsonNode storesB = ok(api.get("/api/v1/stores?pageSize=50", adminB.token));
        assertEquals(2, storesB.get("total").asInt(), "租户 B 应只有 2 家门店: " + storesB);
        for (JsonNode st : storesB.get("items")) {
            assertFalse(st.get("name").asText().startsWith("悦享便利店"), "租户 B 列表出现租户 A 门店: " + st);
            assertTrue(memberOfTenant("org_store", st.get("id").asLong(), tenantB));
        }

        // 租户 B 查租户 A 的会员 → 无结果
        JsonNode membersB = ok(api.get("/api/v1/members?keyword=" + enc("张伟") + "&pageSize=50", adminB.token));
        assertEquals(0, membersB.get("total").asInt(), "租户 B 不应查到租户 A 的会员: " + membersB);

        // 租户 B 直接操作租户 A 的门店（POS 试算/结算）→ 403 无权访问该门店数据
        Map<String, Object> crossCart = cart(store1, skuA, "1", null, null, null);
        expectError(api.post("/api/v1/pos/price-preview", adminB.token, crossCart), 403, "无权访问该门店数据");
        expectError(api.post("/api/v1/pos/checkout", adminB.token,
                withPayments(crossCart, List.of(cash("2.00", "2.00")), "cross-" + UUID.randomUUID())), 403, "无权访问该门店数据");
        // 租户 B 查看租户 A 门店的库存/看板 → 403
        expectError(api.get("/api/v1/dashboard?storeId=" + store1, adminB.token), 403, "无权访问该门店数据");
        expectError(api.get("/api/v1/inventory/stock?storeId=" + store1, adminB.token), 403, "无权访问该门店数据");

        // 租户 B 的仓库下拉选项只返回本租户仓库
        JsonNode whOptsB = ok(api.get("/api/v1/warehouses/options", adminB.token));
        assertFalse(whOptsB.isEmpty(), "租户 B 应有仓库");
        for (JsonNode wh : whOptsB) {
            assertFalse(wh.get("storeId").asLong() == store1 || wh.get("storeId").asLong() == store2,
                    "租户 B 的仓库选项出现租户 A 门店仓库: " + wh);
        }
        // 租户 B 按租户 A 的门店筛选仓库 → 403
        expectError(api.get("/api/v1/warehouses/options?storeId=" + store1, adminB.token), 403, "无权访问该门店数据");
    }

    private boolean memberOfTenant(String table, long id, long tenantId) {
        Integer c = jdbc.queryForObject("select count(*) from " + table + " where id = ? and tenant_id = ?", Integer.class, id, tenantId);
        return c != null && c > 0;
    }

    // ==================== 场景 3：门店 / 仓库数据范围 ====================

    @Test
    @Order(3)
    @DisplayName("场景3：门店/仓库数据范围（仅授权门店可见可操作，越界 403）")
    void s03_storeAndWarehouseScope() {
        // 收银员 2 仅授权万达店（store2）
        JsonNode me2 = ok(api.get("/api/v1/auth/me", cashier2.token));
        assertEquals(1, me2.get("stores").size(), "收银员 2 应只授权 1 家门店");
        assertEquals(store2.longValue(), me2.get("stores").get(0).get("id").asLong());

        // 越权访问总店（store1）→ 403
        expectError(api.get("/api/v1/dashboard?storeId=" + store1, cashier2.token), 403, "无权访问该门店数据");
        expectError(api.get("/api/v1/inventory/stock?storeId=" + store1, cashier2.token), 403, "无权访问该门店数据");
        expectError(api.get("/api/v1/sales/orders?storeId=" + store1, cashier2.token), 403, "无权访问该门店数据");
        // 仓库分页列表按授权门店过滤：越权门店不报错也不泄露数据（返回空列表）
        JsonNode whListCross = ok(api.get("/api/v1/warehouses?storeId=" + store1, cashier2.token));
        assertEquals(0, whListCross.get("total").asInt(), "未授权门店的仓库不得返回: " + whListCross);
        JsonNode whListOwn = ok(api.get("/api/v1/warehouses?pageSize=50", cashier2.token));
        assertTrue(whListOwn.get("total").asInt() > 0, "收银员 2 应能看到授权门店仓库");
        for (JsonNode wh : whListOwn.get("items")) {
            assertEquals(store2.longValue(), wh.get("storeId").asLong(), "仓库列表出现未授权门店: " + wh);
        }
        expectError(api.post("/api/v1/pos/price-preview", cashier2.token, cart(store1, seededSkuA(), "1", null, null, null)),
                403, "无权访问该门店数据");

        // 授权门店（store2）→ 200
        JsonNode d2 = ok(api.get("/api/v1/dashboard?storeId=" + store2, cashier2.token));
        assertNotNull(d2.get("todaySales"));
        JsonNode stock2 = ok(api.get("/api/v1/inventory/stock?storeId=" + store2 + "&pageSize=5", cashier2.token));
        assertTrue(stock2.get("total").asInt() > 0, "万达店应有库存: " + stock2);
        for (JsonNode row : stock2.get("items")) {
            assertEquals(store2.longValue(), row.get("storeId").asLong());
        }
        // 不传 storeId 时也只返回授权门店的数据
        JsonNode stockAll2 = ok(api.get("/api/v1/inventory/stock?pageSize=200", cashier2.token));
        assertTrue(stockAll2.get("total").asInt() > 0);
        for (JsonNode row : stockAll2.get("items")) {
            assertEquals(store2.longValue(), row.get("storeId").asLong(), "未授权门店的库存泄露: " + row);
        }

        // 仓库选项只返回授权门店仓库
        JsonNode whOpts2 = ok(api.get("/api/v1/warehouses/options", cashier2.token));
        assertEquals(1, whOpts2.size(), "收银员 2 的仓库选项应只有 1 个: " + whOpts2);
        assertEquals(store2.longValue(), whOpts2.get(0).get("storeId").asLong());
        assertEquals(wh2.longValue(), whOpts2.get(0).get("id").asLong());

        // 收银员 1 仅授权总店
        JsonNode whOpts1 = ok(api.get("/api/v1/warehouses/options", cashier1.token));
        for (JsonNode wh : whOpts1) {
            assertEquals(store1.longValue(), wh.get("storeId").asLong(), "收银员 1 不应看到其他门店仓库: " + wh);
        }
        expectError(api.get("/api/v1/inventory/stock?storeId=" + store2, cashier1.token), 403, "无权访问该门店数据");

        // 库管员授权两家门店，可看到两个仓库
        JsonNode whOptsKeeper = ok(api.get("/api/v1/warehouses/options", keeper.token));
        List<Long> whIds = new ArrayList<>();
        whOptsKeeper.forEach(w -> whIds.add(w.get("id").asLong()));
        assertTrue(whIds.contains(wh1) && whIds.contains(wh2), "库管员应看到两家门店仓库: " + whIds);

        // 收银员 2 跨门店结算 → 403，且不产生订单
        int before = jdbc.queryForObject("select count(*) from sale_order where client_request_id = 'scope-cross-1'", Integer.class);
        expectError(api.post("/api/v1/pos/checkout", cashier2.token,
                withPayments(cart(store1, seededSkuA(), "1", null, null, null), List.of(cash("2.00", "2.00")), "scope-cross-1")),
                403, "无权访问该门店数据");
        int after = jdbc.queryForObject("select count(*) from sale_order where client_request_id = 'scope-cross-1'", Integer.class);
        assertEquals(before, after, "越权结算不应写入订单");
    }

    // ==================== 场景 4：SKU 与条码唯一性 ====================

    @Test
    @Order(4)
    @DisplayName("场景4：SKU 编码/商品编码/条码租户内唯一，跨租户互不影响")
    void s04_skuAndBarcodeUniqueness() {
        Long catA = createCategory(adminA, "S04");
        String sharedBarcode = nextBarcode();
        String sharedSkuCode = "TSKU-S04-A1";

        // 正常创建
        Map<String, Object> sku1 = skuNode(sharedSkuCode, "测试商品-S04-A1", sharedBarcode, "12.00", "6.00");
        JsonNode p1 = ok(api.post("/api/v1/products/spus", adminA.token, spuBody("TSPU-S04-A1", "测试商品-S04-A1", catA, sku1)));
        long sku1Id = p1.get("skus").get(0).get("id").asLong();

        // 4.1 不同 SKU 使用相同主条码 → 409
        Api.Resp dupBarcode = api.post("/api/v1/products/spus", adminA.token,
                spuBody("TSPU-S04-A2", "测试商品-S04-A2", catA, skuNode("TSKU-S04-A2", "测试商品-S04-A2", sharedBarcode, "9.00", "4.00")));
        expectError(dupBarcode, 409, "条码已被其他 SKU 使用");

        // 4.2 SKU 编码重复（不同 SPU、不同条码）→ 409
        Api.Resp dupSkuCode = api.post("/api/v1/products/spus", adminA.token,
                spuBody("TSPU-S04-A3", "测试商品-S04-A3", catA, skuNode(sharedSkuCode, "测试商品-S04-A3", nextBarcode(), "9.00", "4.00")));
        expectError(dupSkuCode, 409, "SKU 编码已存在");

        // 4.3 SPU 编码重复 → 409
        Api.Resp dupSpuCode = api.post("/api/v1/products/spus", adminA.token,
                spuBody("TSPU-S04-A1", "测试商品-S04-A4", catA, skuNode("TSKU-S04-A4", "测试商品-S04-A4", nextBarcode(), "9.00", "4.00")));
        expectError(dupSpuCode, 409, "商品编码已存在");

        // 4.4 同一次请求内多个 SKU 条码重复 → 409
        Api.Resp dupInRequest = api.post("/api/v1/products/spus", adminA.token,
                spuBody("TSPU-S04-A5", "测试商品-S04-A5", catA,
                        skuNode("TSKU-S04-A5-1", "测试商品-S04-A5-1", nextBarcode(), "9.00", "4.00"),
                        skuNode("TSKU-S04-A5-2", "测试商品-S04-A5-2", "6998000000000", "9.00", "4.00"),
                        skuNode("TSKU-S04-A5-3", "测试商品-S04-A5-3", "6998000000000", "9.00", "4.00")));
        expectError(dupInRequest, 409, "条码在请求中重复");

        // 4.5 追加副条码：与其他 SKU 条码冲突 → 409；正常追加 → 200
        Api.Resp dupSecondary = api.post("/api/v1/products/skus/" + sku1Id + "/barcodes", adminA.token,
                m("barcode", sharedBarcode, "type", "custom"));
        expectError(dupSecondary, 409, "条码已被其他 SKU 使用");

        JsonNode p2 = ok(api.post("/api/v1/products/spus", adminA.token,
                spuBody("TSPU-S04-A6", "测试商品-S04-A6", catA, skuNode("TSKU-S04-A6", "测试商品-S04-A6", nextBarcode(), "9.00", "4.00"))));
        long sku2Id = p2.get("skus").get(0).get("id").asLong();
        String extra = nextBarcode();
        JsonNode added = ok(api.post("/api/v1/products/skus/" + sku2Id + "/barcodes", adminA.token, m("barcode", extra, "type", "custom")));
        assertEquals(extra, added.get("barcode").asText());
        // 该副条码同样受到唯一性保护
        expectError(api.post("/api/v1/products/skus/" + sku1Id + "/barcodes", adminA.token, m("barcode", extra, "type", "custom")),
                409, "条码已被其他 SKU 使用");

        // 4.6 条码格式非法 → 400
        expectError(api.post("/api/v1/products/skus/" + sku1Id + "/barcodes", adminA.token, m("barcode", "a b", "type", "custom")),
                400, "条码格式不正确");

        // 4.7 跨租户：租户 B 可以使用相同条码与相同 SKU 编码（唯一性按租户隔离）
        Long catB = createCategory(adminB, "S04");
        JsonNode pb = ok(api.post("/api/v1/products/spus", adminB.token,
                spuBody("TSPU-S04-B1", "租户B测试商品-S04", catB, skuNode(sharedSkuCode, "租户B测试商品-S04", sharedBarcode, "12.00", "6.00"))));
        assertEquals(sharedBarcode, pb.get("skus").get(0).get("primaryBarcode").asText());
        long skuB = pb.get("skus").get(0).get("id").asLong();
        assertTrue(memberOfTenant("prod_sku", skuB, tenantB));
    }

    // ==================== 场景 5：采购入库、库存流水与幂等 ====================

    @Test
    @Order(5)
    @DisplayName("场景5：采购审批、收货入库写库存流水与成本、重复提交幂等、部分收货与超收校验")
    void s05_purchaseReceiveLedgerAndIdempotency() {
        Long cat = createCategory(adminA, "S05");
        Product p = createProduct(adminA, cat, "S05", "10.00", "2.50");
        assertEquals(0, dbStock(wh1, p.skuId()).compareTo(BigDecimal.ZERO), "新 SKU 初始库存应为 0");

        Long supplier = supplierId();
        // 采购员创建采购单并提交审批
        Map<String, Object> orderBody = m("warehouseId", wh1, "supplierId", supplier, "remark", "自动化测试采购单1",
                "items", List.of(m("skuId", p.skuId(), "qty", bd("10"), "unitCost", bd("2.50"), "remark", "整单收货")));
        JsonNode created = ok(api.post("/api/v1/purchase/orders", buyer.token, orderBody));
        long orderId = created.get("header").get("id").asLong();
        String orderNo = created.get("header").get("orderNo").asText();
        assertEquals("draft", created.get("header").get("status").asText());
        long itemId = created.get("items").get(0).get("id").asLong();

        JsonNode submitted = ok(api.post("/api/v1/purchase/orders/" + orderId + "/submit", buyer.token, null));
        assertEquals("pending", submitted.get("header").get("status").asText());
        // 采购员没有采购审批权限 → 403
        expectError(api.post("/api/v1/purchase/orders/" + orderId + "/approve", buyer.token, null), 403, "需要权限：purchase:approve");
        // 租户管理员审批通过
        JsonNode approved = ok(api.post("/api/v1/purchase/orders/" + orderId + "/approve", adminA.token, null));
        assertEquals("approved", approved.get("header").get("status").asText());

        // 整单收货（幂等键 K1）
        String key1 = "it-s05-k1-" + UUID.randomUUID();
        Map<String, Object> recvBody = m("items", List.of(m("orderItemId", itemId, "qty", bd("10"))),
                "remark", "整单验收", "idempotencyKey", key1);
        JsonNode receipt1 = ok(api.post("/api/v1/purchase/orders/" + orderId + "/receive", adminA.token, recvBody));
        long receiptId = receipt1.get("header").get("id").asLong();
        String receiptNo = receipt1.get("header").get("receiptNo").asText();
        assertNum(receipt1.get("header"), "totalQty", "10");
        assertNum(receipt1.get("header"), "totalAmount", "25.00");
        assertEquals(1, receipt1.get("items").size());
        assertQty(wh1, p.skuId(), "10");
        assertEquals("completed", ok(api.get("/api/v1/purchase/orders/" + orderId, adminA.token)).get("header").get("status").asText());

        // 库存流水：purchase_in 一条，变动前后数量与成本正确
        Map<String, Object> log1 = jdbc.queryForMap("select qty_before, change_qty, qty_after, unit_cost, order_no, biz_type "
                + "from inv_stock_log where warehouse_id = ? and sku_id = ? and biz_type = 'purchase_in' order by id asc limit 1", wh1, p.skuId());
        assertDbNum(log1.get("qty_before"), "0");
        assertDbNum(log1.get("change_qty"), "10");
        assertDbNum(log1.get("qty_after"), "10");
        assertDbNum(log1.get("unit_cost"), "2.5");
        assertEquals(orderNo, log1.get("order_no"));

        // 相同幂等键重复提交 → 返回同一张收货单，库存与流水不重复
        JsonNode receipt1Again = ok(api.post("/api/v1/purchase/orders/" + orderId + "/receive", adminA.token, recvBody));
        assertEquals(receiptId, receipt1Again.get("header").get("id").asLong(), "幂等重放应返回同一张收货单");
        assertEquals(receiptNo, receipt1Again.get("header").get("receiptNo").asText());
        assertQty(wh1, p.skuId(), "10");
        assertEquals(1, countStockLogs(wh1, p.skuId(), "purchase_in"));

        // 幂等键已被其他采购单占用 → 409
        JsonNode order2Created = ok(api.post("/api/v1/purchase/orders", buyer.token, m("warehouseId", wh1, "supplierId", supplier,
                "remark", "自动化测试采购单2", "items", List.of(m("skuId", p.skuId(), "qty", bd("5"), "unitCost", bd("3.00"))))));
        long order2Id = order2Created.get("header").get("id").asLong();
        long item2Id = order2Created.get("items").get(0).get("id").asLong();
        ok(api.post("/api/v1/purchase/orders/" + order2Id + "/submit", buyer.token, null));
        ok(api.post("/api/v1/purchase/orders/" + order2Id + "/approve", adminA.token, null));
        Map<String, Object> reuseKey = m("items", List.of(m("orderItemId", item2Id, "qty", bd("3"))),
                "remark", "复用幂等键", "idempotencyKey", key1);
        expectError(api.post("/api/v1/purchase/orders/" + order2Id + "/receive", adminA.token, reuseKey), 409, "幂等键已被其他采购单使用");
        assertQty(wh1, p.skuId(), "10");

        // 部分收货：3 件 → receiving；超收 → 422；再收 2 件 → completed
        Map<String, Object> recvPart = m("items", List.of(m("orderItemId", item2Id, "qty", bd("3"))),
                "remark", "部分收货", "idempotencyKey", "it-s05-k2-" + UUID.randomUUID());
        JsonNode part = ok(api.post("/api/v1/purchase/orders/" + order2Id + "/receive", adminA.token, recvPart));
        assertNum(part.get("header"), "totalQty", "3");
        assertEquals("receiving", ok(api.get("/api/v1/purchase/orders/" + order2Id, adminA.token)).get("header").get("status").asText());
        assertQty(wh1, p.skuId(), "13");

        // 已收 3，未收 2，再收 3 → 超过未收数量 422，库存不变
        Map<String, Object> overRecv = m("items", List.of(m("orderItemId", item2Id, "qty", bd("3"))),
                "remark", "超收尝试", "idempotencyKey", "it-s05-over-" + UUID.randomUUID());
        expectError(api.post("/api/v1/purchase/orders/" + order2Id + "/receive", adminA.token, overRecv), 422, "超过未收数量");
        assertQty(wh1, p.skuId(), "13");

        Map<String, Object> recvRest = m("items", List.of(m("orderItemId", item2Id, "qty", bd("2"))),
                "remark", "收齐剩余", "idempotencyKey", "it-s05-k3-" + UUID.randomUUID());
        ok(api.post("/api/v1/purchase/orders/" + order2Id + "/receive", adminA.token, recvRest));
        assertEquals("completed", ok(api.get("/api/v1/purchase/orders/" + order2Id, adminA.token)).get("header").get("status").asText());
        assertQty(wh1, p.skuId(), "15");
        assertEquals(3, countStockLogs(wh1, p.skuId(), "purchase_in"), "三次收货应写三条 purchase_in 流水");

        // 已完成采购单再次收货（新幂等键）→ 422
        Map<String, Object> afterDone = m("items", List.of(m("orderItemId", item2Id, "qty", bd("1"))),
                "remark", "完成后收货", "idempotencyKey", "it-s05-k4-" + UUID.randomUUID());
        expectError(api.post("/api/v1/purchase/orders/" + order2Id + "/receive", adminA.token, afterDone), 422, "仅已审批或部分收货的采购单可以收货");
        assertQty(wh1, p.skuId(), "15");

        // 收货单列表可查询到首张收货单
        JsonNode receipts = ok(api.get("/api/v1/purchase/receipts?orderId=" + orderId, adminA.token));
        assertEquals(1, receipts.get("total").asInt());
        assertEquals(receiptNo, receipts.get("items").get(0).get("receiptNo").asText());
    }

    // ==================== 场景 6：并发不超卖 ====================

    @Test
    @Order(6)
    @DisplayName("场景6：高并发结算不超卖（行锁串行化，成功数=库存数，失败回滚无脏数据）")
    void s06_concurrentCheckoutNoOversell() throws Exception {
        Long cat = createCategory(adminA, "S06");
        Product p = createProduct(adminA, cat, "S06", "5.00", "2.00");
        receiveStock(wh1, p.skuId(), "11", "2.00");

        // 预热一笔（确保存在开放班次，并验证单价 5.00 无促销干扰）
        JsonNode warm = buy(adminA, store1, p.skuId(), "1", null);
        assertNum(warm, "payableAmount", "5.00");
        assertQty(wh1, p.skuId(), "10");

        int threads = 15;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<Api.Resp>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                Callable<Api.Resp> task = () -> {
                    Map<String, Object> c = cart(store1, p.skuId(), "1", null, null, null);
                    Map<String, Object> body = withPayments(c, List.of(cash("5.00", "5.00")), "t6-cc-" + idx);
                    startGate.await(10, TimeUnit.SECONDS);
                    return api.post("/api/v1/pos/checkout", adminA.token, body);
                };
                futures.add(pool.submit(task));
            }
            startGate.countDown();
            int success = 0;
            int insufficient = 0;
            for (Future<Api.Resp> f : futures) {
                Api.Resp r = f.get(60, TimeUnit.SECONDS);
                if (r.status() == 200 && r.code() == 0) {
                    success++;
                    assertNum(r.data(), "payableAmount", "5.00");
                } else {
                    expectError(r, 422, "库存不足");
                    insufficient++;
                }
            }
            assertEquals(10, success, "库存 10，应恰好 10 笔成功");
            assertEquals(5, insufficient, "其余 5 笔应因库存不足失败");
        } finally {
            pool.shutdownNow();
        }

        // 最终库存为 0 且不为负；销售流水与订单明细恰好 11 条（含预热），失败请求无残留
        assertQty(wh1, p.skuId(), "0");
        Integer negative = jdbc.queryForObject("select count(*) from inv_stock where sku_id = ? and qty < 0", Integer.class, p.skuId());
        assertEquals(0, negative, "库存不得为负");
        assertEquals(11, countStockLogs(wh1, p.skuId(), "sale_out"));
        Integer orderItems = jdbc.queryForObject("select count(*) from sale_order_item where sku_id = ?", Integer.class, p.skuId());
        assertEquals(11, orderItems, "应恰好生成 11 条订单明细（1 预热 + 10 并发成功）");
        Integer successOrders = jdbc.queryForObject("select count(*) from sale_order where client_request_id like 't6-cc-%'", Integer.class);
        assertEquals(10, successOrders, "失败请求的订单头必须随事务回滚");
        Integer logs = jdbc.queryForObject("select count(*) from inv_stock_log where sku_id = ? and biz_type = 'sale_out'", Integer.class, p.skuId());
        assertEquals(11, logs);
    }

    // ==================== 场景 7：支付、订单、库存一致 + 幂等 ====================

    @Test
    @Order(7)
    @DisplayName("场景7：组合支付、订单金额、支付记录、库存与成本结转一致；clientRequestId 幂等；异常支付被拒绝")
    void s07_paymentOrderInventoryConsistency() {
        Long cat = createCategory(adminA, "S07");
        Product p = createProduct(adminA, cat, "S07", "10.00", "4.00");
        receiveStock(wh1, p.skuId(), "5", "4.00");

        Map<String, Object> c = cart(store1, p.skuId(), "2", null, null, null);
        JsonNode pv = preview(adminA, c);
        assertNum(pv, "totalAmount", "20.00");
        assertNum(pv, "discountAmount", "0.00");
        assertNum(pv, "promotionAmount", "0.00");
        assertNum(pv, "payableAmount", "20.00");

        String clientReq = "t7-order-" + UUID.randomUUID();
        List<Map<String, Object>> payments = List.of(cash("10.00", "20.00"), wechat("10.00"));
        JsonNode order = checkout(adminA, c, payments, clientReq);
        long orderId = order.get("id").asLong();
        String orderNo = order.get("orderNo").asText();

        // 订单金额与支付
        assertEquals("paid", order.get("status").asText());
        assertNum(order, "totalAmount", "20.00");
        assertNum(order, "discountAmount", "0.00");
        assertNum(order, "couponAmount", "0.00");
        assertNum(order, "pointsAmount", "0.00");
        assertNum(order, "payableAmount", "20.00");
        assertNum(order, "receivedAmount", "20.00");
        assertNum(order, "changeAmount", "10.00");
        assertNum(order, "refundedAmount", "0.00");
        assertEquals(2, order.get("payments").size());
        BigDecimal paySum = BigDecimal.ZERO;
        for (JsonNode pay : order.get("payments")) {
            assertEquals("success", pay.get("status").asText());
            paySum = paySum.add(pay.get("amount").decimalValue());
            if ("cash".equals(pay.get("method").asText())) {
                assertNum(pay, "amount", "10.00");
                assertNum(pay, "tenderedAmount", "20.00");
                assertNum(pay, "changeAmount", "10.00");
            }
        }
        assertEquals(0, paySum.compareTo(new BigDecimal("20.00")), "支付合计应等于应收金额");

        // 订单明细成本
        assertEquals(1, order.get("items").size());
        JsonNode item = order.get("items").get(0);
        assertNum(item, "qty", "2");
        assertNum(item, "payableAmount", "20.00");
        assertNum(item, "unitCost", "4");
        assertNum(item, "costAmount", "8.00");

        // 库存减少 2，流水记录成本与前后数量
        assertQty(wh1, p.skuId(), "3");
        Map<String, Object> log = jdbc.queryForMap("select qty_before, change_qty, qty_after, unit_cost, amount, order_no "
                + "from inv_stock_log where sku_id = ? and biz_type = 'sale_out' order by id desc limit 1", p.skuId());
        assertDbNum(log.get("qty_before"), "5");
        assertDbNum(log.get("change_qty"), "-2");
        assertDbNum(log.get("qty_after"), "3");
        assertDbNum(log.get("unit_cost"), "4");
        assertDbNum(log.get("amount"), "-8");
        assertEquals(orderNo, log.get("order_no"));

        // 数据库层三方一致：订单 / 支付 / 财务流水
        Map<String, Object> dbOrder = jdbc.queryForMap("select total_amount, payable_amount, received_amount, change_amount, status from sale_order where id = ?", orderId);
        assertDbNum(dbOrder.get("payable_amount"), "20");
        assertDbNum(dbOrder.get("received_amount"), "20");
        assertDbNum(dbOrder.get("change_amount"), "10");
        assertEquals("paid", dbOrder.get("status"));
        Map<String, Object> dbPay = jdbc.queryForMap("select count(*) cnt, coalesce(sum(amount),0) amt from sale_payment where order_id = ?", orderId);
        assertEquals(2L, ((Number) dbPay.get("cnt")).longValue());
        assertDbNum(dbPay.get("amt"), "20");
        Map<String, Object> dbFin = jdbc.queryForMap("select count(*) cnt, coalesce(sum(amount),0) amt from fin_payment_record "
                + "where tenant_id = ? and biz_no = ? and direction = 'in'", tenantA, orderNo);
        assertEquals(2L, ((Number) dbFin.get("cnt")).longValue());
        assertDbNum(dbFin.get("amt"), "20");
        Map<String, Object> dbItem = jdbc.queryForMap("select cost_amount, payable_amount from sale_order_item where order_id = ?", orderId);
        assertDbNum(dbItem.get("cost_amount"), "8");
        assertDbNum(dbItem.get("payable_amount"), "20");

        // 相同 clientRequestId 重放 → 同一订单，不重复扣库存/写流水
        JsonNode replay = checkout(adminA, c, payments, clientReq);
        assertEquals(orderId, replay.get("id").asLong(), "幂等重放应返回同一订单");
        assertEquals(orderNo, replay.get("orderNo").asText());
        assertQty(wh1, p.skuId(), "3");
        assertEquals(1, jdbc.queryForObject("select count(*) from sale_order where client_request_id = ?", Integer.class, clientReq));
        assertEquals(1, countStockLogs(wh1, p.skuId(), "sale_out"));
        assertEquals(2, jdbc.queryForObject("select count(*) from fin_payment_record where tenant_id = ? and biz_no = ?", Integer.class, tenantA, orderNo));

        // 支付合计不等于应收 → 422，不生成订单与库存变动
        Map<String, Object> mismatchBody = withPayments(c, List.of(cash("19.99", "19.99")), "t7-mismatch-" + UUID.randomUUID());
        expectError(api.post("/api/v1/pos/checkout", adminA.token, mismatchBody), 422, "不一致");
        assertQty(wh1, p.skuId(), "3");
        assertEquals(0, jdbc.queryForObject("select count(*) from sale_order where client_request_id like 't7-mismatch-%'", Integer.class));

        // 现金实收小于支付金额 → 400
        String cashLessKey = "t7-cashless-" + UUID.randomUUID();
        expectError(api.post("/api/v1/pos/checkout", adminA.token, withPayments(c, List.of(cash("20.00", "10.00")), cashLessKey)),
                400, "现金实收金额不能小于支付金额");
        assertEquals(0, jdbc.queryForObject("select count(*) from sale_order where client_request_id = ?", Integer.class, cashLessKey));

        // 库存不足（库存 3，购买 4）→ 422，不生成订单、不扣库存
        Map<String, Object> tooMany = cart(store1, p.skuId(), "4", null, null, null);
        JsonNode pvTooMany = preview(adminA, tooMany);
        String tooManyKey = "t7-stock-" + UUID.randomUUID();
        String tooManyPay = pvTooMany.get("payableAmount").asText();
        expectError(api.post("/api/v1/pos/checkout", adminA.token,
                withPayments(tooMany, List.of(cash(tooManyPay, tooManyPay)), tooManyKey)), 422, "库存不足");
        assertQty(wh1, p.skuId(), "3");
        assertEquals(0, jdbc.queryForObject("select count(*) from sale_order where client_request_id = ?", Integer.class, tooManyKey));
    }

    // ==================== 场景 8：退款与入库回滚 ====================

    @Test
    @Order(8)
    @DisplayName("场景8：部分/整单退款、退货入库与成本冲回、不退货不回库、幂等与超额退款校验")
    void s08_refundAndRestockRollback() {
        Long cat = createCategory(adminA, "S08");
        Product p = createProduct(adminA, cat, "S08", "10.00", "4.00");
        receiveStock(wh1, p.skuId(), "5", "4.00");

        JsonNode order = buy(adminA, store1, p.skuId(), "2", "20.00");
        long orderId = order.get("id").asLong();
        long itemId = order.get("items").get(0).get("id").asLong();
        assertEquals("paid", order.get("status").asText());
        assertQty(wh1, p.skuId(), "3");

        // 部分退款 1 件且退货入库
        String key1 = "t8-r1-" + UUID.randomUUID();
        Map<String, Object> refund1 = m("orderId", orderId, "items", List.of(m("orderItemId", itemId, "qty", bd("1"))),
                "restock", true, "reason", "部分退货入库", "clientRequestId", key1);
        JsonNode r1 = ok(api.post("/api/v1/sales/refunds", adminA.token, refund1));
        long refund1Id = r1.get("id").asLong();
        String refund1No = r1.get("refundNo").asText();
        assertEquals("partial", r1.get("type").asText());
        assertNum(r1, "amount", "10.00");
        assertNum(r1, "costAmount", "4.00");
        assertTrue(r1.get("restock").asBoolean());
        assertEquals("completed", r1.get("status").asText());
        assertEquals("partially_refunded", r1.get("order").get("status").asText());
        assertNum(r1.get("order"), "refundedAmount", "10.00");
        assertNum(r1.get("items").get(0), "qty", "1");
        assertNum(r1.get("items").get(0), "amount", "10.00");

        // 退货入库 +1，按原出库成本 4.00 入库，写 sale_return 流水
        assertQty(wh1, p.skuId(), "4");
        Map<String, Object> retLog = jdbc.queryForMap("select qty_before, change_qty, qty_after, unit_cost, order_no from inv_stock_log "
                + "where sku_id = ? and biz_type = 'sale_return' order by id desc limit 1", p.skuId());
        assertDbNum(retLog.get("qty_before"), "3");
        assertDbNum(retLog.get("change_qty"), "1");
        assertDbNum(retLog.get("qty_after"), "4");
        assertDbNum(retLog.get("unit_cost"), "4");
        assertEquals(refund1No, retLog.get("order_no"));

        // 相同 clientRequestId 重放 → 同一退款单，不重复入库
        JsonNode replay = ok(api.post("/api/v1/sales/refunds", adminA.token, refund1));
        assertEquals(refund1Id, replay.get("id").asLong(), "退款幂等重放应返回同一退款单");
        assertQty(wh1, p.skuId(), "4");
        assertEquals(1, jdbc.queryForObject("select count(*) from sale_refund where order_id = ?", Integer.class, orderId));
        assertEquals(1, countStockLogs(wh1, p.skuId(), "sale_return"));

        // 超过可退数量（剩余 1 件，申请退 2 件）→ 422
        Map<String, Object> over = m("orderId", orderId, "items", List.of(m("orderItemId", itemId, "qty", bd("2"))),
                "restock", true, "reason", "超额退款", "clientRequestId", "t8-over-" + UUID.randomUUID());
        expectError(api.post("/api/v1/sales/refunds", adminA.token, over), 422, "超过可退数量");
        assertQty(wh1, p.skuId(), "4");

        // 退剩余 1 件但不退货入库（restock=false）→ 整单退款完成，成本冲回 0，库存不回补
        Map<String, Object> refund2 = m("orderId", orderId, "items", List.of(m("orderItemId", itemId, "qty", bd("1"))),
                "restock", false, "reason", "剩余退款不回库", "clientRequestId", "t8-r2-" + UUID.randomUUID());
        JsonNode r2 = ok(api.post("/api/v1/sales/refunds", adminA.token, refund2));
        assertEquals("full", r2.get("type").asText());
        assertNum(r2, "amount", "10.00");
        assertNum(r2, "costAmount", "0.00");
        assertFalse(r2.get("restock").asBoolean());
        assertEquals("refunded", r2.get("order").get("status").asText());
        assertNum(r2.get("order"), "refundedAmount", "20.00");
        assertQty(wh1, p.skuId(), "4");
        assertEquals(1, countStockLogs(wh1, p.skuId(), "sale_return"), "不退货入库不应增加库存流水");

        // 已全额退款的订单再次退款 → 422
        Map<String, Object> again = m("orderId", orderId, "items", List.of(m("orderItemId", itemId, "qty", bd("1"))),
                "restock", true, "reason", "重复退款", "clientRequestId", "t8-again-" + UUID.randomUUID());
        expectError(api.post("/api/v1/sales/refunds", adminA.token, again), 422, "订单已全额退款");

        // 退款单列表可见两条记录
        JsonNode refunds = ok(api.get("/api/v1/sales/refunds?orderId=" + orderId + "&pageSize=50", adminA.token));
        assertEquals(2, refunds.get("total").asInt());
    }

    // ==================== 场景 9：优惠券不重复核销与积分流水 ====================

    @Test
    @Order(9)
    @DisplayName("场景9：优惠券仅能核销一次（串行/并发）、积分抵扣与赠送流水、退款不影响已用券")
    void s09_couponSingleRedeemAndPointsLedger() {
        Long cat = createCategory(adminA, "S09");
        Product p = createProduct(adminA, cat, "S09", "10.00", "4.00");
        receiveStock(wh1, p.skuId(), "5", "4.00");

        // 创建会员与优惠券（满 30 减 5）
        JsonNode member = ok(api.post("/api/v1/members", adminA.token, m("name", "测试会员券", "phone", "13977000001", "gender", "unknown")));
        long memberId = member.get("id").asLong();
        assertEquals("普通会员", member.get("levelName").asText());

        String now = LocalDateTime.now().format(DT);
        String from = LocalDateTime.now().minusDays(1).format(DT);
        String to = LocalDateTime.now().plusDays(10).format(DT);
        JsonNode coupon = ok(api.post("/api/v1/marketing/coupons", adminA.token, m(
                "name", "测试满30减5", "type", "cash", "faceValue", bd("5.00"), "minAmount", bd("30.00"),
                "totalQty", 10, "perMemberLimit", 1, "validFrom", from, "validTo", to,
                "scopeType", "all", "scopeIds", List.of(), "status", "active", "description", "自动化测试优惠券")));
        long couponId = coupon.get("id").asLong();

        // 发券
        JsonNode grants = ok(api.post("/api/v1/marketing/coupons/" + couponId + "/grants", adminA.token,
                m("memberId", memberId, "count", 1)));
        assertEquals(1, grants.size());
        String couponCode = grants.get(0).get("code").asText();
        assertEquals("unused", grants.get(0).get("status").asText());

        // 调整积分 +500（写入积分流水）
        JsonNode afterAdjust = ok(api.post("/api/v1/members/" + memberId + "/points/adjust", adminA.token,
                m("points", 500, "remark", "测试初始化积分")));
        assertEquals(500, afterAdjust.get("points").asInt());

        // 预览：总价 40，券减 5，100 积分抵 1 元 → 应收 34
        Map<String, Object> cart1 = cart(store1, p.skuId(), "4", memberId, couponCode, 100);
        JsonNode pv = preview(adminA, cart1);
        assertNum(pv, "totalAmount", "40.00");
        assertNum(pv, "promotionAmount", "0.00");
        assertNum(pv, "memberDiscountAmount", "0.00");
        assertNum(pv, "couponAmount", "5.00");
        assertNum(pv, "pointsAmount", "1.00");
        assertNum(pv, "payableAmount", "34.00");
        assertEquals(100, pv.get("pointsUsed").asInt());
        assertEquals("测试满30减5", pv.get("couponName").asText());

        // 结算：券 + 积分同时使用
        String key1 = "t9-order-" + UUID.randomUUID();
        JsonNode order = checkout(adminA, cart1, List.of(cash("34.00", "34.00")), key1);
        long orderId = order.get("id").asLong();
        assertNum(order, "totalAmount", "40.00");
        assertNum(order, "couponAmount", "5.00");
        assertNum(order, "pointsAmount", "1.00");
        assertNum(order, "discountAmount", "1.00");
        assertNum(order, "payableAmount", "34.00");
        assertEquals(100, order.get("pointsUsed").asInt());
        assertEquals(34, order.get("pointsEarned").asInt(), "普通会员 1 倍积分：34 元应赠送 34 积分");
        assertQty(wh1, p.skuId(), "1");

        // 券已核销：grant 状态 used 且关联订单；优惠券 usedQty = 1
        JsonNode grantList = ok(api.get("/api/v1/marketing/grants?memberId=" + memberId + "&couponId=" + couponId, adminA.token));
        assertEquals(1, grantList.get("total").asInt());
        assertEquals("used", grantList.get("items").get(0).get("status").asText());
        assertEquals(orderId, grantList.get("items").get(0).get("orderId").asLong());
        JsonNode coupons = ok(api.get("/api/v1/marketing/coupons?keyword=" + enc("测试满30减5"), adminA.token));
        assertEquals(1, coupons.get("total").asInt());
        assertEquals(1, coupons.get("items").get(0).get("usedQty").asInt());
        assertEquals(1, coupons.get("items").get(0).get("issuedQty").asInt());

        // 会员积分：500 - 100 + 34 = 434；累计消费 +34；订单数 +1
        JsonNode memberAfter = ok(api.get("/api/v1/members/" + memberId, adminA.token));
        assertEquals(434, memberAfter.get("points").asInt());
        assertNum(memberAfter, "totalConsumed", "34.00");
        assertEquals(1, memberAfter.get("orderCount").asInt());

        // 积分流水：adjust(+500) → redeem(-100) → earn(+34)，前后余额连续且关联订单
        JsonNode logs = ok(api.get("/api/v1/members/" + memberId + "/points/logs?pageSize=50", adminA.token));
        assertEquals(3, logs.get("total").asInt(), "应有 3 条积分流水: " + logs);
        boolean sawAdjust = false, sawRedeem = false, sawEarn = false;
        for (JsonNode l : logs.get("items")) {
            String type = l.get("type").asText();
            if ("adjust".equals(type)) {
                sawAdjust = true;
                assertEquals(500, l.get("points").asInt());
                assertEquals(0, l.get("beforePoints").asInt());
                assertEquals(500, l.get("afterPoints").asInt());
            } else if ("redeem".equals(type)) {
                sawRedeem = true;
                assertEquals(-100, l.get("points").asInt());
                assertEquals(500, l.get("beforePoints").asInt());
                assertEquals(400, l.get("afterPoints").asInt());
                assertEquals(orderId, l.get("orderId").asLong());
            } else if ("earn".equals(type)) {
                sawEarn = true;
                assertEquals(34, l.get("points").asInt());
                assertEquals(400, l.get("beforePoints").asInt());
                assertEquals(434, l.get("afterPoints").asInt());
                assertEquals(orderId, l.get("orderId").asLong());
            }
        }
        assertTrue(sawAdjust && sawRedeem && sawEarn, "积分流水类型不完整: " + logs);

        // 已使用的券不能再次核销：预览给出提示不抵扣；结算严格模式直接 422，且库存/积分不变
        Map<String, Object> reuseCart = cart(store1, p.skuId(), "4", memberId, couponCode, null);
        JsonNode reusePv = preview(adminA, reuseCart);
        assertNum(reusePv, "couponAmount", "0.00");
        assertNum(reusePv, "payableAmount", "40.00");
        assertTrue(reusePv.get("couponNote").asText().contains("优惠券已使用或已失效"), "couponNote=" + reusePv.get("couponNote"));
        expectError(api.post("/api/v1/pos/checkout", adminA.token,
                withPayments(reuseCart, List.of(cash("40.00", "40.00")), "t9-reuse-" + UUID.randomUUID())), 422, "优惠券已使用或已失效");
        assertQty(wh1, p.skuId(), "1");
        assertEquals(434, ok(api.get("/api/v1/members/" + memberId, adminA.token)).get("points").asInt());
        assertEquals(1, jdbc.queryForObject("select count(*) from sale_order_item where sku_id = ?", Integer.class, p.skuId()));

        // 并发核销第二张券：同一张券两个请求同时结算，只能成功一笔
        receiveStock(wh1, p.skuId(), "5", "4.00");
        assertQty(wh1, p.skuId(), "6");
        JsonNode coupon2 = ok(api.post("/api/v1/marketing/coupons", adminA.token, m(
                "name", "测试满10减3", "type", "cash", "faceValue", bd("3.00"), "minAmount", bd("10.00"),
                "totalQty", 5, "perMemberLimit", 1, "validFrom", from, "validTo", to,
                "scopeType", "all", "scopeIds", List.of(), "status", "active", "description", "并发核销测试")));
        long coupon2Id = coupon2.get("id").asLong();
        JsonNode grants2 = ok(api.post("/api/v1/marketing/coupons/" + coupon2Id + "/grants", adminA.token, m("memberId", memberId, "count", 1)));
        String code2 = grants2.get(0).get("code").asText();

        Map<String, Object> cart2 = cart(store1, p.skuId(), "2", memberId, code2, null);
        JsonNode pv2 = preview(adminA, cart2);
        assertNum(pv2, "totalAmount", "20.00");
        assertNum(pv2, "couponAmount", "3.00");
        assertNum(pv2, "payableAmount", "17.00");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Api.Resp>> fs = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                final int idx = i;
                fs.add(pool.submit(() -> {
                    Map<String, Object> body = withPayments(cart2, List.of(cash("17.00", "17.00")), "t9-cc-" + idx);
                    gate.await(10, TimeUnit.SECONDS);
                    return api.post("/api/v1/pos/checkout", adminA.token, body);
                }));
            }
            gate.countDown();
            int okCount = 0;
            int failCount = 0;
            for (Future<Api.Resp> f : fs) {
                Api.Resp r = f.get(60, TimeUnit.SECONDS);
                if (r.status() == 200 && r.code() == 0) {
                    okCount++;
                    assertNum(r.data(), "couponAmount", "3.00");
                    assertNum(r.data(), "payableAmount", "17.00");
                } else {
                    assertTrue(r.status() == 409 || r.status() == 422, "并发用券失败应为 409/422，实际: " + r);
                    assertTrue(r.message().contains("优惠券"), "并发用券失败信息应提示优惠券问题: " + r);
                    failCount++;
                }
            }
            assertEquals(1, okCount, "同一张券并发结算只能成功一笔");
            assertEquals(1, failCount);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            pool.shutdownNow();
        }

        // 库存只扣一笔（6 → 4），订单只多一笔，券 usedQty = 1
        assertQty(wh1, p.skuId(), "4");
        assertEquals(2, jdbc.queryForObject("select count(*) from sale_order_item where sku_id = ?", Integer.class, p.skuId()));
        assertEquals(0, jdbc.queryForObject("select count(*) from sale_order where client_request_id like 't9-cc-%'", Integer.class) - 1);
        JsonNode coupons2 = ok(api.get("/api/v1/marketing/coupons?keyword=" + enc("测试满10减3"), adminA.token));
        assertEquals(1, coupons2.get("items").get(0).get("usedQty").asInt());
        JsonNode grants2After = ok(api.get("/api/v1/marketing/grants?memberId=" + memberId + "&couponId=" + coupon2Id, adminA.token));
        assertEquals("used", grants2After.get("items").get(0).get("status").asText());
        assertEquals(0, jdbc.queryForObject("select count(*) from mkt_coupon_grant where coupon_id = ? and status = 'used'", Integer.class, coupon2Id) - 1);
    }

    // ==================== 场景 10：报表口径 ====================

    @Test
    @Order(10)
    @DisplayName("场景10：报表口径（新店样本精确核对销售/成本/毛利/退款/看板/排行/导出/日结重建）")
    void s10_reportMetrics() {
        String today = LocalDate.now().format(D);

        // 新建独立门店（自动创建门店仓），报表数据完全可控
        JsonNode store = ok(api.post("/api/v1/stores", adminA.token, m(
                "code", "R10", "name", "自动化报表店", "address", "测试地址", "phone", "13800009999", "managerName", "测试店长",
                "businessHours", "09:00-21:00", "status", "active", "isMain", false, "openedAt", "2026-01-01", "remark", "自动化测试门店")));
        long rStore = store.get("id").asLong();
        assertNotNull(store.get("warehouses"));
        long rWh = store.get("warehouses").get(0).get("id").asLong();

        Long cat = createCategory(adminA, "S10");
        Product p = createProduct(adminA, cat, "S10", "20.00", "8.00");
        receiveStock(rWh, p.skuId(), "10", "8.00");

        // 订单 A：2 件，现金实收 50，找零 10 → 应收 40
        JsonNode orderA = buy(adminA, rStore, p.skuId(), "2", "50.00");
        assertNum(orderA, "payableAmount", "40.00");
        assertNum(orderA, "changeAmount", "10.00");
        // 订单 B：1 件，微信 → 应收 20
        Map<String, Object> cartB = cart(rStore, p.skuId(), "1", null, null, null);
        JsonNode pvB = preview(adminA, cartB);
        assertNum(pvB, "payableAmount", "20.00");
        JsonNode orderB = checkout(adminA, cartB, List.of(wechat("20.00")), "t10-b-" + UUID.randomUUID());
        assertNum(orderB, "payableAmount", "20.00");

        // ---- 退款前报表 ----
        JsonNode sales = ok(api.get("/api/v1/reports/sales?storeId=" + rStore + "&startDate=" + today + "&endDate=" + today, adminA.token));
        assertEquals(2, sales.get("orderCount").asLong());
        assertEquals(0, sales.get("refundCount").asLong());
        assertNum(sales, "totalAmount", "60.00");
        assertNum(sales, "discountAmount", "0.00");
        assertNum(sales, "couponAmount", "0.00");
        assertNum(sales, "payableAmount", "60.00");
        assertNum(sales, "refundAmount", "0.00");
        assertNum(sales, "costAmount", "24.00");
        assertNum(sales, "grossProfit", "36.00");
        assertNum(sales, "grossMargin", "60.00");
        assertNum(sales, "avgOrderValue", "30.00");
        assertEquals(1, sales.get("rows").size(), "应只有今天的日汇总行");
        JsonNode dayRow = sales.get("rows").get(0);
        assertEquals(today, dayRow.get("date").asText());
        assertNum(dayRow, "orderCount", "2");
        assertNum(dayRow, "payableAmount", "60.00");
        assertNum(dayRow, "costAmount", "24.00");
        assertNum(dayRow, "grossProfit", "36.00");

        JsonNode dash = ok(api.get("/api/v1/dashboard?storeId=" + rStore, adminA.token));
        assertNum(dash, "todaySales", "60.00");
        assertNum(dash, "todayGrossProfit", "36.00");
        assertEquals(2, dash.get("todayOrders").asLong());
        assertNum(dash, "todayRefund", "0.00");

        JsonNode products = ok(api.get("/api/v1/reports/products?storeId=" + rStore + "&startDate=" + today + "&endDate=" + today, adminA.token));
        assertEquals(1, products.size(), "该门店只卖过 1 个 SKU: " + products);
        JsonNode prodRow = products.get(0);
        assertEquals(p.skuId().longValue(), prodRow.get("skuId").asLong());
        assertNum(prodRow, "qty", "3");
        assertNum(prodRow, "amount", "60.00");
        assertNum(prodRow, "costAmount", "24.00");
        assertNum(prodRow, "grossProfit", "36.00");

        JsonNode cats = ok(api.get("/api/v1/reports/categories?storeId=" + rStore + "&startDate=" + today + "&endDate=" + today, adminA.token));
        assertEquals(1, cats.size());
        assertEquals(cat.longValue(), cats.get(0).get("categoryId").asLong());
        assertNum(cats.get(0), "qty", "3");
        assertNum(cats.get(0), "amount", "60.00");
        assertNum(cats.get(0), "grossProfit", "36.00");

        // ---- 订单 A 全额退款（退货入库，成本同时冲回 16）----
        Map<String, Object> refundBody = m("orderId", orderA.get("id").asLong(),
                "items", List.of(m("orderItemId", orderA.get("items").get(0).get("id").asLong(), "qty", bd("2"))),
                "restock", true, "reason", "报表口径测试退款", "clientRequestId", "t10-rf-" + UUID.randomUUID());
        JsonNode refund = ok(api.post("/api/v1/sales/refunds", adminA.token, refundBody));
        assertNum(refund, "amount", "40.00");
        assertNum(refund, "costAmount", "16.00");
        assertEquals("full", refund.get("type").asText());

        // ---- 退款后报表：应收 60，退款 40，净成本 24-16=8，毛利 60-40-8=12，毛利率 12/20=60% ----
        JsonNode sales2 = ok(api.get("/api/v1/reports/sales?storeId=" + rStore + "&startDate=" + today + "&endDate=" + today, adminA.token));
        assertEquals(2, sales2.get("orderCount").asLong());
        assertEquals(1, sales2.get("refundCount").asLong());
        assertNum(sales2, "totalAmount", "60.00");
        assertNum(sales2, "payableAmount", "60.00");
        assertNum(sales2, "refundAmount", "40.00");
        assertNum(sales2, "costAmount", "8.00");
        assertNum(sales2, "grossProfit", "12.00");
        assertNum(sales2, "grossMargin", "60.00");
        assertNum(sales2, "avgOrderValue", "30.00");
        JsonNode dayRow2 = sales2.get("rows").get(0);
        assertNum(dayRow2, "refundAmount", "40.00");
        assertNum(dayRow2, "costAmount", "8.00");
        assertNum(dayRow2, "grossProfit", "12.00");

        JsonNode dash2 = ok(api.get("/api/v1/dashboard?storeId=" + rStore, adminA.token));
        assertNum(dash2, "todaySales", "20.00");
        assertNum(dash2, "todayRefund", "40.00");
        assertNum(dash2, "todayGrossProfit", "12.00");
        assertEquals(2, dash2.get("todayOrders").asLong());

        JsonNode products2 = ok(api.get("/api/v1/reports/products?storeId=" + rStore + "&startDate=" + today + "&endDate=" + today, adminA.token));
        assertEquals(1, products2.size());
        assertNum(products2.get(0), "qty", "1");
        assertNum(products2.get(0), "amount", "20.00");
        assertNum(products2.get(0), "costAmount", "8.00");
        assertNum(products2.get(0), "grossProfit", "12.00");

        // CSV 导出包含当日行与合计
        Api.Resp csv = api.get("/api/v1/reports/export?type=sales&storeId=" + rStore + "&startDate=" + today + "&endDate=" + today, adminA.token);
        assertEquals(200, csv.status(), "CSV 导出失败: " + csv);
        assertNotNull(csv.raw());
        assertTrue(csv.raw().contains(today), "CSV 应包含当日日期: " + csv.raw());
        assertTrue(csv.raw().contains("合计"), "CSV 应包含合计行: " + csv.raw());

        // 日结汇总重建（默认近 7 天）并校验落库的汇总金额
        JsonNode rebuilt = ok(api.post("/api/v1/reports/rebuild?storeId=" + rStore, adminA.token, null));
        assertTrue(rebuilt.asInt() >= 1, "重建日结应至少处理 1 天: " + rebuilt);
        Map<String, Object> summary = jdbc.queryForMap("select order_count, payable_amount, refund_amount, gross_profit from fin_daily_summary "
                + "where store_id = ? and biz_date = ?", rStore, LocalDate.now());
        assertEquals(2, ((Number) summary.get("order_count")).intValue());
        assertDbNum(summary.get("payable_amount"), "60");
        assertDbNum(summary.get("refund_amount"), "40");
        assertDbNum(summary.get("gross_profit"), "12");
    }

    // ==================== 场景 11：H5 盘点提交审批 ====================

    @Test
    @Order(11)
    @DisplayName("场景11：H5 盘点流程（创建快照→录入实盘→提交复核→审批通过调账/驳回/取消，权限与状态校验）")
    void s11_stocktakeSubmitApproveWorkflow() {
        Long cat = createCategory(adminA, "S11");
        Product p = createProduct(adminA, cat, "S11", "10.00", "4.00");
        receiveStock(wh1, p.skuId(), "10", "4.00");
        assertQty(wh1, p.skuId(), "10");

        // 库管员（H5 端角色）创建盘点任务，仅盘该 SKU
        JsonNode created = ok(api.post("/api/v1/inventory/stocktakes", keeper.token, m(
                "warehouseId", wh1, "name", "自动化盘点-主流程", "skuIds", List.of(p.skuId()), "remark", "H5 验收测试")));
        JsonNode header = created.get("header");
        long stId = header.get("id").asLong();
        String stNo = header.get("stocktakeNo").asText();
        assertEquals("counting", header.get("status").asText());
        assertEquals(1, header.get("itemCount").asInt());
        assertEquals(0, header.get("countedCount").asInt());
        JsonNode stItem = created.get("items").get(0);
        long itemId = stItem.get("id").asLong();
        assertNum(stItem, "systemQty", "10");
        assertTrue(stItem.get("actualQty").isNull(), "新建盘点单实盘数量应为空");
        assertNotNull(created.get("storeIds"));

        // 未录入实盘直接提交 → 422
        expectError(api.post("/api/v1/inventory/stocktakes/" + stId + "/submit-review", keeper.token, null), 422, "请至少录入一个商品");

        // 录入实盘 7（盘亏 3）→ 差异金额 -12.00
        JsonNode counted = ok(api.put("/api/v1/inventory/stocktakes/" + stId + "/count", keeper.token, m(
                "items", List.of(m("itemId", itemId, "actualQty", bd("7"), "remark", "货架少 3 件")))));
        assertEquals(1, counted.get("header").get("countedCount").asInt());
        JsonNode countedItem = counted.get("items").get(0);
        assertNum(countedItem, "actualQty", "7");
        assertNum(countedItem, "diffQty", "-3");
        assertNum(countedItem, "diffAmount", "-12.00");

        // 提交复核
        JsonNode submitted = ok(api.post("/api/v1/inventory/stocktakes/" + stId + "/submit-review", keeper.token, null));
        assertEquals("pending_review", submitted.get("header").get("status").asText());
        // 重复提交 → 422
        expectError(api.post("/api/v1/inventory/stocktakes/" + stId + "/submit-review", keeper.token, null), 422, "当前状态不可提交复核");
        // 未审批前库存不变
        assertQty(wh1, p.skuId(), "10");

        // 收银员无审批权限 → 403
        expectError(api.post("/api/v1/inventory/stocktakes/" + stId + "/approve", cashier1.token, m("reason", "越权审批")),
                403, "需要权限：inventory:approve");

        // 店长（有 inventory:approve）审批通过 → 库存调账为 7，生成盘亏流水
        JsonNode approved = ok(api.post("/api/v1/inventory/stocktakes/" + stId + "/approve", manager.token, m("reason", "同意")));
        assertEquals("approved", approved.get("header").get("status").asText());
        assertFalse(approved.get("header").get("reviewedByName").isNull());
        JsonNode approvedItem = approved.get("items").get(0);
        assertNum(approvedItem, "diffQty", "-3");
        assertNum(approvedItem, "diffAmount", "-12.00");
        assertQty(wh1, p.skuId(), "7");
        Map<String, Object> stLog = jdbc.queryForMap("select qty_before, change_qty, qty_after, order_no, biz_type from inv_stock_log "
                + "where sku_id = ? and biz_type = 'stocktake_loss' order by id desc limit 1", p.skuId());
        assertDbNum(stLog.get("qty_before"), "10");
        assertDbNum(stLog.get("change_qty"), "-3");
        assertDbNum(stLog.get("qty_after"), "7");
        assertEquals(stNo, stLog.get("order_no"));
        // 重复审批 → 422
        expectError(api.post("/api/v1/inventory/stocktakes/" + stId + "/approve", manager.token, m("reason", "重复审批")),
                422, "仅待复核的盘点单可以审批");

        // H5 详情接口返回完整明细
        JsonNode detail = ok(api.get("/api/v1/inventory/stocktakes/" + stId, keeper.token));
        assertEquals(stId, detail.get("header").get("id").asLong());
        assertEquals(1, detail.get("items").size());
        assertNum(detail.get("items").get(0), "systemQty", "10");
        assertNum(detail.get("items").get(0), "actualQty", "7");

        // 驳回流程：第二次盘点（系统 7，实盘 9），提交后店长驳回 → 状态 rejected，库存不变
        JsonNode created2 = ok(api.post("/api/v1/inventory/stocktakes", keeper.token, m(
                "warehouseId", wh1, "name", "自动化盘点-驳回流程", "skuIds", List.of(p.skuId()), "remark", "H5 验收测试")));
        long st2Id = created2.get("header").get("id").asLong();
        long item2Id = created2.get("items").get(0).get("id").asLong();
        assertNum(created2.get("items").get(0), "systemQty", "7");
        ok(api.put("/api/v1/inventory/stocktakes/" + st2Id + "/count", keeper.token,
                m("items", List.of(m("itemId", item2Id, "actualQty", bd("9"), "remark", "多出 2 件")))));
        ok(api.post("/api/v1/inventory/stocktakes/" + st2Id + "/submit-review", keeper.token, null));
        JsonNode rejected = ok(api.post("/api/v1/inventory/stocktakes/" + st2Id + "/reject", manager.token, m("reason", "数量有误，重新盘点")));
        assertEquals("rejected", rejected.get("header").get("status").asText());
        assertQty(wh1, p.skuId(), "7");
        assertEquals(0, countStockLogs(wh1, p.skuId(), "stocktake_profit"));

        // 取消流程：盘点中的任务可取消；取消后不可再录入
        JsonNode created3 = ok(api.post("/api/v1/inventory/stocktakes", keeper.token, m(
                "warehouseId", wh1, "name", "自动化盘点-取消流程", "skuIds", List.of(p.skuId()), "remark", "H5 验收测试")));
        long st3Id = created3.get("header").get("id").asLong();
        assertEquals(200, api.post("/api/v1/inventory/stocktakes/" + st3Id + "/cancel", keeper.token, null).status());
        assertEquals("cancelled", ok(api.get("/api/v1/inventory/stocktakes/" + st3Id, keeper.token)).get("header").get("status").asText());
        long item3Id = created3.get("items").get(0).get("id").asLong();
        expectError(api.put("/api/v1/inventory/stocktakes/" + st3Id + "/count", keeper.token,
                m("items", List.of(m("itemId", item3Id, "actualQty", bd("1"))))), 422, "仅盘点中的任务可以录入实盘数量");

        // 收银员 2（仅授权万达店）查看总店盘点单 → 403
        expectError(api.get("/api/v1/inventory/stocktakes/" + stId, cashier2.token), 403, "无权访问该门店数据");
    }

    // ==================== 场景 12：Redis 不可用降级 ====================

    @Test
    @Order(12)
    @DisplayName("场景12：Redis 不可用时自动降级（memory 模式）：健康检查报告降级，核心业务全程可用")
    void s12_redisUnavailableFallback() {
        Api.Resp health = api.get("/api/v1/health", null);
        assertEquals(200, health.status(), "健康检查接口应可访问: " + health);
        JsonNode data = ok(health);
        assertEquals("UP", data.get("status").asText(), "数据库正常时整体状态应为 UP: " + data);
        assertTrue(data.get("database").get("ok").asBoolean());
        assertEquals("11", data.get("migration").get("version").asText(), "Flyway 应已迁移到 V11");
        assertEquals(11, data.get("migration").get("applied").asInt());
        JsonNode redis = data.get("redis");
        assertFalse(redis.get("ok").asBoolean(), "测试环境 Redis 应处于不可用状态: " + redis);
        assertTrue(redis.get("degraded").asBoolean());
        assertEquals("memory", redis.get("fallbackMode").asText());

        // 所有 Redis 能力降级后仍可用：登录（限流计数走内存）、鉴权缓存（内存/回源）、
        // 库存行锁并发（场景6 已由数据库行锁保证）与业务写入均不受影响；此处再验证一次完整链路
        Session s = login("demo_a_keeper", demoPwd);
        assertEquals(200, api.get("/api/v1/auth/me", s.token()).status());
        // Redis 作为分布式锁的场景（simple 锁降级为本地锁）不影响库存查询与看板
        JsonNode stock = ok(api.get("/api/v1/inventory/stock?storeId=" + store2 + "&pageSize=5", s.token()));
        assertTrue(stock.get("total").asInt() > 0);
        JsonNode dashboard = ok(api.get("/api/v1/dashboard?storeId=" + store2, s.token()));
        assertNotNull(dashboard.get("todaySales"));

        // 内存降级计数仍然生效：未登录请求维持 401，不因缓存缺失而出错
        expectError(api.get("/api/v1/auth/me", null), 401, "未登录");
    }

    // ==================== 通用测试辅助 ====================

    private Session login(String username, String password) {
        Api.Resp r = api.post("/api/v1/auth/login", null, m("username", username, "password", password));
        assertEquals(200, r.status(), "登录失败 [" + username + "]: " + r);
        assertEquals(0, r.code(), "登录业务码异常 [" + username + "]: " + r);
        JsonNode d = r.data();
        assertNotNull(d.get("token"), "登录响应缺少 token: " + r);
        assertNotNull(d.get("user"), "登录响应缺少 user: " + r);
        return new Session(d.get("token").asText(), d.get("user"));
    }

    private JsonNode ok(Api.Resp r) {
        assertEquals(200, r.status(), "期望 HTTP 200，实际: " + r);
        assertEquals(0, r.code(), "期望业务码 0，实际: " + r);
        return r.data();
    }

    private void expectError(Api.Resp r, int status, String msgPart) {
        assertEquals(status, r.status(), "期望 HTTP " + status + "，实际: " + r);
        assertNotNull(r.body(), "错误响应应为 JSON 包裹: " + r);
        assertTrue(r.code() != 0, "错误响应 code 不应为 0: " + r);
        assertFalse(r.message().isBlank(), "错误响应应包含提示信息: " + r);
        if (msgPart != null) {
            assertTrue(r.message().contains(msgPart), "响应 message 应包含 [" + msgPart + "]，实际: " + r.message());
        }
    }

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            r.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return r;
    }

    private static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String nextBarcode() {
        return String.format("6999%09d", BARCODE_SEQ.getAndIncrement());
    }

    private void assertNum(JsonNode node, String field, String expected) {
        assertNotNull(node, "节点为空，无法校验字段 " + field);
        JsonNode v = node.get(field);
        assertNotNull(v, "字段 " + field + " 不存在: " + node);
        assertTrue(v.isNumber(), "字段 " + field + " 不是数值: " + v);
        BigDecimal actual = v.decimalValue();
        assertEquals(0, actual.compareTo(new BigDecimal(expected)),
                "字段 " + field + " 期望 " + expected + "，实际 " + actual + "（节点: " + node + "）");
    }

    private void assertDbNum(Object actual, String expected) {
        assertNotNull(actual, "数据库字段为空，期望 " + expected);
        BigDecimal a = new BigDecimal(actual.toString());
        assertEquals(0, a.compareTo(new BigDecimal(expected)), "数据库值期望 " + expected + "，实际 " + a);
    }

    private void assertQty(Long warehouseId, Long skuId, String expected) {
        BigDecimal actual = dbStock(warehouseId, skuId);
        assertEquals(0, actual.compareTo(new BigDecimal(expected)),
                "仓库 " + warehouseId + " SKU " + skuId + " 库存期望 " + expected + "，实际 " + actual);
    }

    private BigDecimal dbStock(Long warehouseId, Long skuId) {
        BigDecimal v = jdbc.queryForObject("select coalesce(sum(qty),0) from inv_stock where warehouse_id = ? and sku_id = ?",
                BigDecimal.class, warehouseId, skuId);
        return v == null ? BigDecimal.ZERO : v;
    }

    private int countStockLogs(Long warehouseId, Long skuId, String bizType) {
        Integer c = jdbc.queryForObject("select count(*) from inv_stock_log where warehouse_id = ? and sku_id = ? and biz_type = ?",
                Integer.class, warehouseId, skuId, bizType);
        return c == null ? 0 : c;
    }

    // ---------- 业务数据构造 ----------

    private Long seededSkuA() {
        return jdbc.queryForObject("select id from prod_sku where tenant_id = ? and code = 'SK002'", Long.class, tenantA);
    }

    private Long createCategory(Session s, String key) {
        JsonNode c = ok(api.post("/api/v1/products/categories", s.token(), m(
                "name", "测试分类-" + key, "code", "TC-" + key, "sort", 99, "status", "active")));
        return c.get("id").asLong();
    }

    private Map<String, Object> skuNode(String code, String name, String barcode, String salePrice, String purchasePrice) {
        return m("code", code, "name", name, "specs", List.of(m("name", "规格", "value", "标准")),
                "primaryBarcode", barcode, "salePrice", bd(salePrice), "purchasePrice", bd(purchasePrice),
                "unit", "件", "isWeighed", false, "status", "active");
    }

    private Map<String, Object> spuBody(String code, String name, Long categoryId, Map<String, Object>... skus) {
        return m("code", code, "name", name, "categoryId", categoryId, "unit", "件",
                "taxRate", bd("0"), "isWeighed", false, "status", "active", "skus", List.of(skus));
    }

    private Product createProduct(Session s, Long categoryId, String key, String salePrice, String purchasePrice) {
        String barcode = nextBarcode();
        String skuCode = "TSKU-" + key;
        JsonNode spu = ok(api.post("/api/v1/products/spus", s.token(),
                spuBody("TSPU-" + key, "测试商品-" + key, categoryId, skuNode(skuCode, "测试商品-" + key, barcode, salePrice, purchasePrice))));
        JsonNode sku = spu.get("skus").get(0);
        return new Product(spu.get("id").asLong(), sku.get("id").asLong(), skuCode, barcode);
    }

    private Long supplierId() {
        if (supplierId == null) {
            JsonNode opts = ok(api.get("/api/v1/suppliers/options", adminA.token));
            assertFalse(opts.isEmpty(), "演示租户应有供应商");
            supplierId = opts.get(0).get("id").asLong();
        }
        return supplierId;
    }

    /** 以租户管理员身份走完整采购入库流程，给指定仓库补充库存（用于构造测试前置库存） */
    private JsonNode receiveStock(Long warehouseId, Long skuId, String qty, String unitCost) {
        JsonNode created = ok(api.post("/api/v1/purchase/orders", adminA.token, m(
                "warehouseId", warehouseId, "supplierId", supplierId(), "remark", "自动化测试备货",
                "items", List.of(m("skuId", skuId, "qty", bd(qty), "unitCost", bd(unitCost))))));
        long orderId = created.get("header").get("id").asLong();
        long itemId = created.get("items").get(0).get("id").asLong();
        ok(api.post("/api/v1/purchase/orders/" + orderId + "/submit", adminA.token, null));
        ok(api.post("/api/v1/purchase/orders/" + orderId + "/approve", adminA.token, null));
        return ok(api.post("/api/v1/purchase/orders/" + orderId + "/receive", adminA.token, m(
                "items", List.of(m("orderItemId", itemId, "qty", bd(qty))),
                "remark", "自动化测试收货", "idempotencyKey", "auto-" + UUID.randomUUID())));
    }

    private Map<String, Object> cart(Long storeId, Long skuId, String qty, Long memberId, String couponCode, Integer pointsToUse) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("storeId", storeId);
        b.put("items", List.of(m("skuId", skuId, "qty", bd(qty))));
        if (memberId != null) b.put("memberId", memberId);
        if (couponCode != null) b.put("couponCode", couponCode);
        if (pointsToUse != null && pointsToUse > 0) b.put("pointsToUse", pointsToUse);
        return b;
    }

    private Map<String, Object> withPayments(Map<String, Object> cart, List<Map<String, Object>> payments, String clientRequestId) {
        Map<String, Object> b = new LinkedHashMap<>(cart);
        b.put("payments", payments);
        if (clientRequestId != null) b.put("clientRequestId", clientRequestId);
        return b;
    }

    private Map<String, Object> cash(String amount, String tendered) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("method", "cash");
        p.put("amount", bd(amount));
        if (tendered != null) p.put("tenderedAmount", bd(tendered));
        return p;
    }

    private Map<String, Object> wechat(String amount) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("method", "wechat");
        p.put("amount", bd(amount));
        return p;
    }

    private JsonNode preview(Session s, Map<String, Object> cart) {
        return ok(api.post("/api/v1/pos/price-preview", s.token(), cart));
    }

    private JsonNode checkout(Session s, Map<String, Object> cart, List<Map<String, Object>> payments, String clientRequestId) {
        return ok(api.post("/api/v1/pos/checkout", s.token(), withPayments(cart, payments, clientRequestId)));
    }

    /** 无会员、无券的简单现金结算：按预览应收金额付款 */
    private JsonNode buy(Session s, Long storeId, Long skuId, String qty, String tendered) {
        Map<String, Object> c = cart(storeId, skuId, qty, null, null, null);
        JsonNode pv = preview(s, c);
        String payable = pv.get("payableAmount").asText();
        return checkout(s, c, List.of(cash(payable, tendered == null ? payable : tendered)), "it-buy-" + UUID.randomUUID());
    }
}
