package com.storepilot.modules.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.modules.ai.dto.AiDtos.QueryVO;
import com.storepilot.modules.ai.entity.AiQueryLog;
import com.storepilot.modules.ai.mapper.AiQueryLogMapper;
import com.storepilot.modules.report.dto.ReportDtos.*;
import com.storepilot.modules.report.service.ReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 智能问数：只允许访问预定义的白名单查询意图，绝不生成或执行任意 SQL。
 * 未配置大模型时使用规则解析（mode=rule）；配置 OpenAI 兼容接口后由模型做意图分类（mode=ai），
 * 执行仍走白名单逻辑，失败自动回退规则模式。每次提问都会写入 ai_query_log 审计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiQueryService {

    private static final Set<String> INTENTS = Set.of("sales_summary", "top_products", "stock_alert", "stock_query",
            "slow_moving", "member_stats", "gross_profit", "purchase_summary", "pending_approvals", "forecast_guide", "unknown");
    private static final Set<String> PERIODS = Set.of("today", "yesterday", "month", "7d", "30d");

    private final AiQueryLogMapper queryLogMapper;
    private final ReportService reportService;
    private final StoreScopeService storeScope;
    private final NamedParameterJdbcTemplate jdbc;

    @Value("${storepilot.ai.base-url:}")
    private String baseUrl;
    @Value("${storepilot.ai.api-key:}")
    private String apiKey;
    @Value("${storepilot.ai.model:}")
    private String model;
    @Value("${storepilot.ai.timeout-ms:20000}")
    private int timeoutMs;

    public static final List<String[]> SUGGESTIONS = List.of(
            new String[]{"今天卖了多少钱？", "今日销售"},
            new String[]{"近7天畅销商品有哪些？", "畅销商品"},
            new String[]{"哪些商品需要补货？", "补货提醒"},
            new String[]{"哪些商品滞销了？", "滞销商品"},
            new String[]{"近30天毛利情况怎么样？", "毛利分析"},
            new String[]{"本月会员消费占比是多少？", "会员分析"},
            new String[]{"本月采购金额汇总", "采购汇总"},
            new String[]{"现在有哪些待审批单据？", "待审批"}
    );

    private record Parsed(String intent, String period, String keyword, String mode, String model, int promptTokens, int completionTokens) {}

    public QueryVO ask(String question, Long storeId) {
        long startMs = System.currentTimeMillis();
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        String q = question == null ? "" : question.trim();
        if (q.isEmpty()) throw BizException.badRequest("请输入问题");
        if (q.length() > 500) throw BizException.badRequest("问题过长");
        Long sid = storeId == null ? null : storeScope.requireStore(storeId);

        long t0 = System.currentTimeMillis();
        Parsed parsed = parseByRule(q);
        if (hasLlm()) {
            try {
                Parsed llm = parseByLlm(q);
                if (llm != null) parsed = llm;
            } catch (Exception e) {
                log.warn("大模型意图解析失败，回退规则模式: {}", e.getMessage());
            }
        }

        AiQueryLog logRow = new AiQueryLog();
        logRow.setTenantId(tenantId);
        logRow.setUserId(user.getUserId());
        logRow.setUserName(user.getName());
        logRow.setQuestion(q);
        logRow.setIntent(parsed.intent());
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("period", parsed.period());
        params.put("keyword", parsed.keyword());
        params.put("storeId", sid);
        logRow.setParams(JsonUtil.toJson(params));
        logRow.setMode(parsed.mode());
        logRow.setModel(parsed.model());
        logRow.setPromptTokens(parsed.promptTokens());
        logRow.setCompletionTokens(parsed.completionTokens());
        logRow.setCost(BigDecimal.ZERO);
        long parseMs = System.currentTimeMillis() - t0;

        try {
            Map<String, Object> result = execute(tenantId, sid, parsed);
            String answer = (String) result.get("answer");
            Object data = result.get("data");
            List<String> sources = (List<String>) result.get("sources");
            logRow.setAnswer(answer);
            logRow.setDataSources(JsonUtil.toJson(sources == null ? List.of() : sources));
            logRow.setStatus("success");
            int latency = (int) (System.currentTimeMillis() - startMs);
            logRow.setLatencyMs(latency);
            queryLogMapper.insert(logRow);
            return new QueryVO(q, parsed.intent(), answer, data, parsed.mode(), parsed.model(), latency, logRow.getCreatedAt() == null ? LocalDateTime.now() : logRow.getCreatedAt());
        } catch (Exception e) {
            logRow.setStatus("failed");
            String err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            logRow.setError(err.length() > 280 ? err.substring(0, 280) : err);
            logRow.setLatencyMs((int) (System.currentTimeMillis() - startMs));
            try {
                queryLogMapper.insert(logRow);
            } catch (Exception ignore) {
            }
            log.warn("智能问数执行失败: {}", err);
            throw BizException.business("智能问数执行失败，请稍后重试");
        }
    }

    // ==================== 规则解析 ====================

    private Parsed parseByRule(String q) {
        Parsed p = new Parsed("unknown", "7d", null, "rule", null, 0, 0);
        if (containsAny(q, "预测")) {
            return with(p, "forecast_guide", "7d", null);
        }
        if (containsAny(q, "畅销", "卖得最好", "热销", "销量排行", "销量前", "销售排行", "最好卖", "卖得好")) {
            return with(p, "top_products", detectPeriod(q, "7d"), null);
        }
        if (containsAny(q, "滞销", "卖不动", "积压", "周转慢", "周转天数")) {
            return with(p, "slow_moving", "30d", null);
        }
        if (containsAny(q, "缺货", "库存不足", "需要补货", "该补货", "补什么货", "补货建议", "补货提醒", "库存预警", "低于预警")) {
            return with(p, "stock_alert", "30d", null);
        }
        if (containsAny(q, "毛利", "利润", "赚了多少")) {
            return with(p, "gross_profit", detectPeriod(q, "30d"), null);
        }
        if (containsAny(q, "会员")) {
            return with(p, "member_stats", detectPeriod(q, "30d"), null);
        }
        if (containsAny(q, "采购") || containsAny(q, "进货")) {
            return with(p, "purchase_summary", detectPeriod(q, "month"), null);
        }
        if (containsAny(q, "待审批", "待处理", "待审核", "审批单", "要审批")) {
            return with(p, "pending_approvals", "7d", null);
        }
        if (containsAny(q, "库存") || containsAny(q, "还有多少", "还剩多少")) {
            return with(p, "stock_query", "7d", extractKeyword(q));
        }
        if (containsAny(q, "销售", "营业额", "营收", "卖了", "收入", "业绩", "订单", "流水", "多少钱")) {
            return with(p, "sales_summary", detectPeriod(q, "today"), null);
        }
        return p;
    }

    private Parsed with(Parsed base, String intent, String period, String keyword) {
        return new Parsed(intent, period, keyword, base.mode(), base.model(), base.promptTokens(), base.completionTokens());
    }

    private boolean containsAny(String q, String... keys) {
        for (String k : keys) if (q.contains(k)) return true;
        return false;
    }

    private String detectPeriod(String q, String def) {
        if (containsAny(q, "今天", "今日", "当天")) return "today";
        if (containsAny(q, "昨天", "昨日")) return "yesterday";
        if (containsAny(q, "本月", "这个月", "当月")) return "month";
        if (containsAny(q, "近30天", "最近30天", "30天", "近一个月", "上个月")) return "30d";
        if (containsAny(q, "近7天", "最近7天", "7天", "本周", "近一周", "一周")) return "7d";
        return def;
    }

    private String extractKeyword(String q) {
        String kw = q;
        for (String w : new String[]{"请问", "帮我查一下", "帮我查", "查一下", "查询", "看看", "看一下", "现在", "目前", "我们", "门店",
                "商品", "这个", "这款", "还有多少", "还剩多少", "有多少", "多少", "库存", "剩余", "还剩", "还有", "的", "吗", "呢", "？", "?", "，", ",", "。", " "}) {
            kw = kw.replace(w, "");
        }
        kw = kw.trim();
        if (kw.length() > 30) kw = kw.substring(0, 30);
        return kw.isEmpty() ? null : kw;
    }

    // ==================== 大模型意图分类（可选） ====================

    private boolean hasLlm() {
        return apiKey != null && !apiKey.isBlank() && baseUrl != null && !baseUrl.isBlank();
    }

    private Parsed parseByLlm(String q) throws Exception {
        String url = baseUrl.endsWith("/") ? baseUrl + "chat/completions" : baseUrl + "/chat/completions";
        String system = "你是零售门店经营系统的意图分类器。只允许以下意图：" + String.join(", ", INTENTS)
                + "。period 只能取 today, yesterday, month, 7d, 30d。"
                + "请只输出一个 JSON 对象，不要输出任何解释，格式：{\"intent\":\"...\",\"period\":\"7d\",\"keyword\":\"\"}。"
                + "其中 keyword 仅用于 stock_query（商品名称关键词），其它意图为空字符串。"
                + "若问题不属于任何意图，intent 输出 unknown。";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model == null || model.isBlank() ? "gpt-4o-mini" : model);
        body.put("temperature", 0);
        body.put("messages", List.of(Map.of("role", "system", "content", system), Map.of("role", "user", "content", q)));
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 5000))).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(JsonUtil.toJson(body)))
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() / 100 != 2) throw new IllegalStateException("LLM HTTP " + resp.statusCode());
        JsonNode root = JsonUtil.mapper().readTree(resp.body());
        String content = root.path("choices").path(0).path("message").path("content").asText("");
        content = content.trim();
        if (content.startsWith("```")) {
            content = content.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```\\s*$", "").trim();
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) return null;
        JsonNode node = JsonUtil.mapper().readTree(content.substring(start, end + 1));
        String intent = node.path("intent").asText("unknown");
        if (!INTENTS.contains(intent)) intent = "unknown";
        String period = node.path("period").asText("7d");
        if (!PERIODS.contains(period)) period = "7d";
        String keyword = node.path("keyword").asText("");
        if (keyword != null && keyword.length() > 30) keyword = keyword.substring(0, 30);
        int pt = root.path("usage").path("prompt_tokens").asInt(0);
        int ct = root.path("usage").path("completion_tokens").asInt(0);
        String usedModel = root.path("model").asText(model);
        return new Parsed(intent, period, keyword == null || keyword.isBlank() ? null : keyword.trim(), "ai", usedModel, pt, ct);
    }

    // ==================== 白名单执行 ====================

    private Map<String, Object> execute(Long tenantId, Long storeId, Parsed parsed) {
        LocalDate today = LocalDate.now();
        LocalDate[] range = resolveRange(parsed.period(), today);
        List<Long> stores;
        if (storeId != null) {
            stores = List.of(storeId);
        } else {
            stores = storeScope.accessibleStoreIds();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        switch (parsed.intent()) {
            case "sales_summary" -> {
                SalesReportVO r = reportService.salesReport(storeId, range[0], range[1]);
                BigDecimal net = r.payableAmount().subtract(r.refundAmount());
                String answer = label(parsed.period(), range) + "共完成 " + r.orderCount() + " 笔销售订单，销售额（应收）"
                        + fmt(r.payableAmount()) + " 元，退款 " + fmt(r.refundAmount()) + " 元，净销售额 " + fmt(net) + " 元，毛利 "
                        + fmt(r.grossProfit()) + " 元（毛利率 " + r.grossMargin() + "%），客单价 " + fmt(r.avgOrderValue()) + " 元。";
                out.put("answer", answer);
                out.put("data", r);
                out.put("sources", List.of("sale_order", "sale_order_item", "sale_refund"));
            }
            case "top_products" -> {
                int days = "30d".equals(parsed.period()) || "month".equals(parsed.period()) ? 30 : 7;
                LocalDate s = "month".equals(parsed.period()) ? today.withDayOfMonth(1) : today.minusDays(days - 1);
                List<TopProduct> list = reportService.productRank(storeId, s, today, 5);
                String answer;
                if (list.isEmpty()) {
                    answer = "所选时间范围内暂无销售商品数据。";
                } else {
                    StringBuilder sb = new StringBuilder("近 " + days + " 天畅销商品 TOP" + list.size() + "：");
                    int i = 1;
                    for (TopProduct p : list) {
                        sb.append(i++).append(". ").append(p.skuName()).append("（净销 ").append(fmt(p.qty())).append(" 件，销售额 ")
                                .append(fmt(p.amount())).append(" 元，毛利 ").append(fmt(p.grossProfit())).append(" 元）；");
                    }
                    answer = sb.toString();
                }
                out.put("answer", answer);
                out.put("data", list);
                out.put("sources", List.of("sale_order", "sale_order_item", "prod_sku"));
            }
            case "stock_alert" -> {
                MapSqlParameterSource p = new MapSqlParameterSource().addValue("tid", tenantId).addValue("stores", stores);
                List<Map<String, Object>> rows = jdbc.query("SELECT s.store_id, st.name store_name, k.code sku_code, k.name sku_name, "
                        + "s.qty, r.min_qty FROM inv_stock s JOIN inv_stock_rule r ON r.tenant_id = s.tenant_id AND r.store_id = s.store_id "
                        + "AND r.sku_id = s.sku_id AND r.is_active = TRUE "
                        + "JOIN org_store st ON st.id = s.store_id AND st.tenant_id = s.tenant_id "
                        + "JOIN prod_sku k ON k.id = s.sku_id AND k.tenant_id = s.tenant_id "
                        + "WHERE s.tenant_id = :tid AND s.store_id IN (:stores) AND s.qty <= r.min_qty "
                        + "ORDER BY (s.qty - r.min_qty) ASC, r.min_qty DESC LIMIT 10", p, (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("storeId", rs.getLong("store_id"));
                    m.put("storeName", rs.getString("store_name"));
                    m.put("skuCode", rs.getString("sku_code"));
                    m.put("skuName", rs.getString("sku_name"));
                    m.put("qty", rs.getBigDecimal("qty"));
                    m.put("minQty", rs.getBigDecimal("min_qty"));
                    return m;
                });
                String answer;
                if (rows.isEmpty()) {
                    answer = "当前没有低于预警值的库存商品。如需更精细的补货建议，可前往「AI 智能经营中心 - 补货建议」生成分析。";
                } else {
                    StringBuilder sb = new StringBuilder("当前有 " + rows.size() + " 个商品库存低于预警值：");
                    for (Map<String, Object> m : rows) {
                        sb.append(m.get("storeName")).append("「").append(m.get("skuName")).append("」库存 ")
                                .append(fmt((BigDecimal) m.get("qty"))).append("（预警值 ").append(fmt((BigDecimal) m.get("minQty")))
                                .append("）；");
                    }
                    sb.append("建议及时补货，可在「AI 智能经营中心 - 补货建议」生成采购建议。");
                    answer = sb.toString();
                }
                out.put("answer", answer);
                out.put("data", rows);
                out.put("sources", List.of("inv_stock", "inv_stock_rule"));
            }
            case "stock_query" -> {
                String kw = parsed.keyword();
                if (kw == null || kw.isBlank()) {
                    out.put("answer", "请告诉我具体商品名称，例如「可乐 还有多少库存？」。");
                    out.put("data", List.of());
                    out.put("sources", List.of());
                } else {
                    MapSqlParameterSource p = new MapSqlParameterSource().addValue("tid", tenantId).addValue("stores", stores)
                            .addValue("kw", "%" + kw + "%");
                    List<Map<String, Object>> skus = jdbc.query("SELECT id, code, name FROM prod_sku WHERE tenant_id = :tid "
                            + "AND deleted_at IS NULL AND (name ILIKE :kw OR code ILIKE :kw OR primary_barcode ILIKE :kw) LIMIT 10", p,
                            (rs, i) -> Map.of("id", rs.getLong("id"), "code", rs.getString("code"), "name", rs.getString("name")));
                    if (skus.isEmpty()) {
                        out.put("answer", "未找到与「" + kw + "」匹配的商品，请尝试更精确的商品名称或编码。");
                        out.put("data", List.of());
                        out.put("sources", List.of("prod_sku"));
                    } else {
                        List<Long> ids = skus.stream().map(m -> (Long) m.get("id")).toList();
                        MapSqlParameterSource sp = new MapSqlParameterSource().addValue("tid", tenantId).addValue("stores", stores)
                                .addValue("ids", ids).addValue("sid", storeId);
                        List<Map<String, Object>> rows = jdbc.query("SELECT st.name store_name, k.code sku_code, k.name sku_name, "
                                + "COALESCE(SUM(s.qty),0) qty FROM prod_sku k "
                                + "LEFT JOIN inv_stock s ON s.sku_id = k.id AND s.tenant_id = k.tenant_id AND s.store_id IN (:stores) "
                                + "LEFT JOIN org_store st ON st.id = s.store_id AND st.tenant_id = s.tenant_id "
                                + "WHERE k.tenant_id = :tid AND k.id IN (:ids) GROUP BY st.name, k.code, k.name ORDER BY k.code, st.name", sp,
                                (rs, i) -> {
                                    Map<String, Object> m = new LinkedHashMap<>();
                                    m.put("storeName", rs.getString("store_name") == null ? "未分配门店" : rs.getString("store_name"));
                                    m.put("skuCode", rs.getString("sku_code"));
                                    m.put("skuName", rs.getString("sku_name"));
                                    m.put("qty", rs.getBigDecimal("qty"));
                                    return m;
                                });
                        StringBuilder sb = new StringBuilder("「" + kw + "」相关商品库存：");
                        for (Map<String, Object> m : rows) {
                            sb.append(m.get("skuName")).append("（").append(m.get("skuCode")).append("）").append(m.get("storeName"))
                                    .append(" ").append(fmt((BigDecimal) m.get("qty"))).append(" 件；");
                        }
                        out.put("answer", sb.toString());
                        out.put("data", rows);
                        out.put("sources", List.of("prod_sku", "inv_stock"));
                    }
                }
            }
            case "slow_moving" -> {
                InventoryReportVO inv = reportService.inventoryReport(storeId, null, 30, 500);
                List<InventoryRow> slow = inv.rows().stream().filter(InventoryRow::slowMoving).limit(8).toList();
                String answer;
                if (slow.isEmpty()) {
                    answer = "当前库存中没有 30 天以上未动销的滞销商品。" + (inv.slowMovingCount() > 0 ? "（共 " + inv.slowMovingCount() + " 个）" : "");
                } else {
                    StringBuilder sb = new StringBuilder("当前滞销（超过 30 天未动销）商品共 " + inv.slowMovingCount() + " 个，占用资金 "
                            + fmt(inv.slowMovingAmount()) + " 元，重点商品：");
                    for (InventoryRow r : slow) {
                        sb.append(r.storeName()).append("「").append(r.skuName()).append("」库存 ").append(fmt(r.qty())).append(" 件，占用 ")
                                .append(fmt(r.amount())).append(" 元").append(r.daysSinceLastSale() == null ? "（从未销售）" : "（" + r.daysSinceLastSale() + " 天未销）").append("；");
                    }
                    answer = sb.toString();
                }
                out.put("answer", answer);
                out.put("data", slow);
                out.put("sources", List.of("inv_stock", "sale_order", "sale_order_item"));
            }
            case "member_stats" -> {
                MemberReportVO r = reportService.memberReport(storeId, range[0], range[1]);
                String answer = "当前会员总数 " + r.totalMembers() + " 人，" + label(parsed.period(), range) + "新增 " + r.newMembers()
                        + " 人；会员消费 " + fmt(r.memberSales()) + " 元，占总销售 " + r.memberShare() + "%（" + r.memberOrderCount()
                        + " 笔订单）；累计发放积分 " + r.pointsIssued() + "，消耗积分 " + r.pointsRedeemed() + "，会员储值余额合计 "
                        + fmt(r.totalBalance()) + " 元。";
                out.put("answer", answer);
                out.put("data", r);
                out.put("sources", List.of("mbr_member", "mbr_points_log", "sale_order"));
            }
            case "gross_profit" -> {
                SalesReportVO r = reportService.salesReport(storeId, range[0], range[1]);
                String answer = label(parsed.period(), range) + "销售额 " + fmt(r.payableAmount()) + " 元，退款 " + fmt(r.refundAmount())
                        + " 元，销售成本 " + fmt(r.costAmount()) + " 元，毛利 " + fmt(r.grossProfit()) + " 元，毛利率 " + r.grossMargin() + "%。";
                out.put("answer", answer);
                out.put("data", r);
                out.put("sources", List.of("sale_order", "sale_order_item", "sale_refund"));
            }
            case "purchase_summary" -> {
                PurchaseReportVO r = reportService.purchaseReport(storeId, range[0], range[1]);
                String answer = label(parsed.period(), range) + "采购订单 " + r.orderCount() + " 笔，采购金额 " + fmt(r.totalAmount())
                        + " 元，已入库金额 " + fmt(r.receivedAmount()) + " 元，采购退货 " + fmt(r.returnAmount()) + " 元；当前待审批采购单 "
                        + r.pendingCount() + " 笔。";
                out.put("answer", answer);
                out.put("data", r);
                out.put("sources", List.of("pur_order", "pur_receipt", "pur_return"));
            }
            case "pending_approvals" -> {
                DashboardVO d = reportService.dashboard(storeId);
                int total = (int) (d.pendingPurchase() + d.pendingReturn() + d.pendingStocktake() + d.pendingTransfer() + d.pendingAdjustment());
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("purchase", d.pendingPurchase());
                data.put("purchaseReturn", d.pendingReturn());
                data.put("stocktake", d.pendingStocktake());
                data.put("transfer", d.pendingTransfer());
                data.put("adjustment", d.pendingAdjustment());
                String answer = "当前共有 " + total + " 笔待审批/待处理单据：采购单 " + d.pendingPurchase() + " 笔、采购退货 " + d.pendingReturn()
                        + " 笔、盘点单 " + d.pendingStocktake() + " 笔、调拨单 " + d.pendingTransfer() + " 笔、库存调整 " + d.pendingAdjustment() + " 笔。";
                out.put("answer", answer);
                out.put("data", data);
                out.put("sources", List.of("pur_order", "pur_return", "inv_stocktake", "inv_transfer", "inv_adjustment"));
            }
            case "forecast_guide" -> {
                out.put("answer", "销量预测请前往「AI 智能经营中心 - 销量预测」：选择门店、SKU 与预测天数（7/14/30 天）后创建任务，系统会基于历史销量使用周内季节性加权移动平均（seasonal_wma）计算未来预测与 90% 预测区间，并给出回测 MAE/MAPE，任务完成后会站内通知您。");
                out.put("data", null);
                out.put("sources", List.of("ai_forecast_task"));
            }
            default -> {
                out.put("answer", "抱歉，我暂时只能回答以下经营问题：今日/近7天销售额、畅销商品、库存预警与补货、商品库存查询（如「可乐 还有多少库存」）、滞销商品、毛利情况、会员消费、采购汇总、待审批单据。您可以在下方点击示例问题快速提问。");
                out.put("data", null);
                out.put("sources", List.of());
            }
        }
        if (("sales_summary".equals(parsed.intent()) || "gross_profit".equals(parsed.intent())) && !"unknown".equals(parsed.intent())) {
            // 已在 data 中返回完整报表数据
        }
        return out;
    }

    private LocalDate[] resolveRange(String period, LocalDate today) {
        if ("today".equals(period)) return new LocalDate[]{today, today};
        if ("yesterday".equals(period)) return new LocalDate[]{today.minusDays(1), today.minusDays(1)};
        if ("month".equals(period)) return new LocalDate[]{today.withDayOfMonth(1), today};
        if ("30d".equals(period)) return new LocalDate[]{today.minusDays(29), today};
        return new LocalDate[]{today.minusDays(6), today};
    }

    private String label(String period, LocalDate[] range) {
        if ("today".equals(period)) return "今天";
        if ("yesterday".equals(period)) return "昨天";
        if ("month".equals(period)) return "本月";
        if ("30d".equals(period)) return "近 30 天";
        if ("7d".equals(period)) return "近 7 天";
        return range[0] + " 至 " + range[1];
    }

    private String fmt(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
