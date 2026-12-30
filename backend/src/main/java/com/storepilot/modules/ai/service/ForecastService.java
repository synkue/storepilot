package com.storepilot.modules.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.exception.BizException;
import com.storepilot.common.redis.RedisService;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.common.security.StoreScopeService;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.modules.ai.dto.AiDtos.*;
import com.storepilot.modules.ai.entity.AiForecastTask;
import com.storepilot.modules.ai.mapper.AiForecastTaskMapper;
import com.storepilot.modules.notification.service.NotificationService;
import com.storepilot.modules.org.entity.OrgStore;
import com.storepilot.modules.org.mapper.OrgStoreMapper;
import com.storepilot.modules.product.entity.ProdSku;
import com.storepilot.modules.product.mapper.ProdSkuMapper;
import com.storepilot.modules.tenant.service.TenantConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 销量预测：Redis 队列异步执行 + 定时补偿扫描；算法为周内季节性加权移动平均（seasonal_wma），
 * 通过留出最后 7 天回测给出 MAE / MAPE 与 90% 预测区间；历史有效销售天数不足 7 天时返回 insufficient_data。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ForecastService {

    public static final String QUEUE = "ai:forecast";
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int MAX_RETRY = 3;
    private static final int MIN_DATA_DAYS = 7;

    private final AiForecastTaskMapper taskMapper;
    private final ProdSkuMapper skuMapper;
    private final OrgStoreMapper storeMapper;
    private final NotificationService notificationService;
    private final TenantConfigService configService;
    private final StoreScopeService storeScope;
    private final RedisService redisService;
    private final NamedParameterJdbcTemplate jdbc;

    @Value("${storepilot.ai.forecast.history-days:120}")
    private int historyDays;

    // ==================== 任务接口 ====================

    @Transactional(rollbackFor = Exception.class)
    public ForecastTaskVO createTask(ForecastReq req) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        int horizon = req.horizonDays();
        if (horizon != 7 && horizon != 14 && horizon != 30) throw BizException.badRequest("预测天数仅支持 7、14 或 30 天");
        Long storeId = storeScope.requireStore(req.storeId());
        OrgStore store = storeMapper.selectById(storeId);
        if (store == null || !tenantId.equals(store.getTenantId()) || store.getDeletedAt() != null) {
            throw BizException.badRequest("门店不存在");
        }
        ProdSku sku = skuMapper.selectById(req.skuId());
        if (sku == null || !tenantId.equals(sku.getTenantId()) || sku.getDeletedAt() != null) {
            throw BizException.badRequest("商品不存在");
        }
        AiForecastTask t = new AiForecastTask();
        t.setTenantId(tenantId);
        t.setStoreId(storeId);
        t.setSkuId(sku.getId());
        t.setHorizonDays(horizon);
        t.setStatus("pending");
        t.setAlgorithm("seasonal_wma");
        t.setDataDays(0);
        t.setRetryCount(0);
        t.setCreatedBy(user.getUserId());
        t.setCreatedByName(user.getName());
        taskMapper.insert(t);
        redisService.enqueue(QUEUE, JsonUtil.toJson(Map.of("taskId", t.getId(), "tenantId", tenantId)));
        return toVOs(List.of(t)).get(0);
    }

    public PageResult<ForecastTaskVO> listTasks(Long storeId, String status, PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        LambdaQueryWrapper<AiForecastTask> w = new LambdaQueryWrapper<>();
        w.eq(AiForecastTask::getTenantId, tenantId);
        if (storeId != null) {
            w.eq(AiForecastTask::getStoreId, storeScope.requireStore(storeId));
        } else {
            List<Long> ids = storeScope.accessibleStoreIds();
            if (ids.isEmpty()) return new PageResult<>(List.of(), 0, pq.safePage(), pq.safePageSize());
            w.in(AiForecastTask::getStoreId, ids);
        }
        if (status != null && !status.isBlank()) w.eq(AiForecastTask::getStatus, status);
        w.orderByDesc(AiForecastTask::getId);
        Page<AiForecastTask> page = taskMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()), w);
        return new PageResult<>(toVOs(page.getRecords()), page.getTotal(), page.getCurrent(), page.getSize());
    }

    public ForecastTaskVO getTask(Long id) {
        Long tenantId = AuthContext.requireTenantId();
        AiForecastTask t = taskMapper.selectById(id);
        if (t == null || !tenantId.equals(t.getTenantId())) throw BizException.notFound("预测任务不存在");
        if (!storeScope.canAccessStore(t.getStoreId())) throw BizException.forbidden("无权访问该门店预测任务");
        return toVOs(List.of(t)).get(0);
    }

    private List<ForecastTaskVO> toVOs(List<AiForecastTask> tasks) {
        if (tasks.isEmpty()) return List.of();
        Set<Long> storeIds = tasks.stream().map(AiForecastTask::getStoreId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> skuIds = tasks.stream().map(AiForecastTask::getSkuId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> storeNames = storeIds.isEmpty() ? Map.of() : storeMapper.selectBatchIds(storeIds).stream()
                .collect(Collectors.toMap(OrgStore::getId, OrgStore::getName));
        Map<Long, ProdSku> skus = skuIds.isEmpty() ? Map.of() : skuMapper.selectBatchIds(skuIds).stream()
                .collect(Collectors.toMap(ProdSku::getId, s -> s));
        return tasks.stream().map(t -> {
            ProdSku sku = skus.get(t.getSkuId());
            ForecastResultVO result = null;
            if (t.getResult() != null && !t.getResult().isBlank()) {
                try {
                    result = JsonUtil.mapper().readValue(t.getResult(), ForecastResultVO.class);
                } catch (Exception e) {
                    result = null;
                }
            }
            return new ForecastTaskVO(t.getId(), t.getStoreId(), storeNames.get(t.getStoreId()), t.getSkuId(),
                    sku == null ? null : sku.getCode(), sku == null ? null : sku.getName(), t.getHorizonDays(), t.getStatus(),
                    t.getAlgorithm(), t.getDataDays(), t.getMae(), t.getMape(), result, t.getError(), t.getRetryCount(),
                    t.getCreatedBy(), t.getCreatedByName(), t.getStartedAt(), t.getFinishedAt(), t.getCreatedAt());
        }).toList();
    }

    // ==================== 异步执行 ====================

    @Scheduled(fixedDelay = 2500, initialDelay = 4000)
    public void pollQueue() {
        try {
            for (int i = 0; i < 5; i++) {
                String payload = redisService.dequeue(QUEUE);
                if (payload == null) break;
                try {
                    Map<String, Object> m = JsonUtil.toMap(payload);
                    Object idObj = m.get("taskId");
                    if (idObj == null) continue;
                    process(Long.parseLong(String.valueOf(idObj)));
                } catch (Exception e) {
                    log.warn("处理 AI 预测队列消息失败: {}", e.getMessage());
                }
            }
            sweepPending();
        } catch (Exception e) {
            log.warn("AI 预测队列轮询异常: {}", e.getMessage());
        }
    }

    /** 补偿扫描：队列消息丢失或入队失败时，仍能捡起超时的 pending 任务 */
    private void sweepPending() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id FROM ai_forecast_task WHERE status = 'pending' AND created_at < now() - interval '20 seconds' ORDER BY id LIMIT 3",
                new MapSqlParameterSource());
        for (Map<String, Object> row : rows) {
            try {
                process(((Number) row.get("id")).longValue());
            } catch (Exception e) {
                log.warn("补偿处理预测任务失败: {}", e.getMessage());
            }
        }
    }

    public void process(Long taskId) {
        AiForecastTask t = taskMapper.selectById(taskId);
        if (t == null || !"pending".equals(t.getStatus())) return;
        AuthContext.runAs(AuthContext.systemUser(t.getTenantId(), List.of(t.getStoreId())), () -> processInternal(taskId));
    }

    private void processInternal(Long taskId) {
        int claimed = taskMapper.update(null, new LambdaUpdateWrapper<AiForecastTask>()
                .eq(AiForecastTask::getId, taskId).eq(AiForecastTask::getStatus, "pending")
                .set(AiForecastTask::getStatus, "running").set(AiForecastTask::getStartedAt, LocalDateTime.now()));
        if (claimed != 1) return;
        AiForecastTask t = taskMapper.selectById(taskId);
        try {
            execute(t);
        } catch (Exception e) {
            log.warn("销量预测任务 {} 执行失败: {}", taskId, e.getMessage());
            int retry = (t.getRetryCount() == null ? 0 : t.getRetryCount()) + 1;
            String err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (err.length() > 450) err = err.substring(0, 450);
            if (retry < MAX_RETRY) {
                taskMapper.update(null, new LambdaUpdateWrapper<AiForecastTask>().eq(AiForecastTask::getId, taskId)
                        .set(AiForecastTask::getStatus, "pending").set(AiForecastTask::getRetryCount, retry)
                        .set(AiForecastTask::getError, err));
                redisService.enqueue(QUEUE, JsonUtil.toJson(Map.of("taskId", taskId, "tenantId", t.getTenantId())));
            } else {
                taskMapper.update(null, new LambdaUpdateWrapper<AiForecastTask>().eq(AiForecastTask::getId, taskId)
                        .set(AiForecastTask::getStatus, "failed").set(AiForecastTask::getRetryCount, retry)
                        .set(AiForecastTask::getError, err).set(AiForecastTask::getFinishedAt, LocalDateTime.now()));
                notifyResult(t, false, err);
            }
        }
    }

    private static class Model {
        BigDecimal level = ZERO;
        double[] weekdayFactor = {1, 1, 1, 1, 1, 1, 1, 1};
        BigDecimal seasonFactor = BigDecimal.ONE;

        BigDecimal forecast(LocalDate date) {
            double f = level.doubleValue() * weekdayFactor[date.getDayOfWeek().getValue()] * seasonFactor.doubleValue();
            if (f < 0) f = 0;
            return BigDecimal.valueOf(f).setScale(4, RoundingMode.HALF_UP);
        }
    }

    /** 用 [0, endInclusive] 的训练数据拟合：最近 28 天线性加权均值作为基准水平 + 近 8 周周内季节性因子 */
    private Model fit(List<LocalDate> dates, List<BigDecimal> ys, int endInclusive, BigDecimal seasonFactor) {
        Model m = new Model();
        m.seasonFactor = seasonFactor;
        int len = endInclusive + 1;
        int win = Math.min(28, len);
        double wSum = 0, vSum = 0;
        for (int i = 0; i < win; i++) {
            double w = i + 1;
            double v = ys.get(endInclusive - win + 1 + i).doubleValue();
            wSum += w;
            vSum += w * v;
        }
        m.level = BigDecimal.valueOf(win > 0 ? vSum / wSum : 0).setScale(4, RoundingMode.HALF_UP);
        int fWin = Math.min(56, len);
        double[] sums = new double[8];
        int[] cnts = new int[8];
        double total = 0;
        int totalCnt = 0;
        for (int i = len - fWin; i < len; i++) {
            int dow = dates.get(i).getDayOfWeek().getValue();
            double v = ys.get(i).doubleValue();
            sums[dow] += v;
            cnts[dow]++;
            total += v;
            totalCnt++;
        }
        double overall = totalCnt > 0 ? total / totalCnt : 0;
        for (int dow = 1; dow <= 7; dow++) {
            if (overall <= 0) {
                m.weekdayFactor[dow] = 1.0;
                continue;
            }
            // 以整体均值为先验做平滑，避免某星期样本过少导致极端系数
            double factor = ((sums[dow] + overall) / (cnts[dow] + 1)) / overall;
            m.weekdayFactor[dow] = Math.max(0.6, Math.min(1.8, factor));
        }
        return m;
    }

    private void execute(AiForecastTask t) {
        LocalDate today = LocalDate.now();
        int hd = Math.max(30, historyDays);
        LocalDate start = today.minusDays(hd - 1L);
        Map<LocalDate, BigDecimal> series = new LinkedHashMap<>();
        for (LocalDate d = start; !d.isAfter(today); d = d.plusDays(1)) series.put(d, ZERO);
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("tid", t.getTenantId()).addValue("sid", t.getStoreId())
                .addValue("skuId", t.getSkuId()).addValue("start", start).addValue("today", today);
        jdbc.query("SELECT o.biz_date d, COALESCE(SUM(i.qty - i.refunded_qty),0) q FROM sale_order_item i "
                + "JOIN sale_order o ON o.id = i.order_id AND o.tenant_id = i.tenant_id "
                + "WHERE o.tenant_id = :tid AND o.store_id = :sid AND i.sku_id = :skuId "
                + "AND o.biz_date BETWEEN :start AND :today GROUP BY o.biz_date", p, rs -> {
            LocalDate d = rs.getObject("d", LocalDate.class);
            if (series.containsKey(d)) {
                BigDecimal q = rs.getBigDecimal("q");
                series.put(d, q == null ? ZERO : q.max(ZERO));
            }
        });
        List<LocalDate> dates = new ArrayList<>(series.keySet());
        List<BigDecimal> ys = new ArrayList<>(series.values());
        int dataDays = (int) ys.stream().filter(v -> v.signum() > 0).count();

        List<ForecastHistoryPoint> historyList = new ArrayList<>();
        int histStart = Math.max(0, ys.size() - 30);
        for (int i = histStart; i < ys.size(); i++) historyList.add(new ForecastHistoryPoint(dates.get(i), ys.get(i)));

        if (dataDays < MIN_DATA_DAYS) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("summary", "历史销量数据不足：近 " + hd + " 天有效销售天数为 " + dataDays + " 天（至少需要 "
                    + MIN_DATA_DAYS + " 天），暂不生成预测结果。");
            result.put("holdoutDays", 0);
            result.put("points", List.of());
            result.put("history", historyList);
            result.put("params", Map.of("windowDays", hd, "dataDays", dataDays));
            taskMapper.update(null, new LambdaUpdateWrapper<AiForecastTask>().eq(AiForecastTask::getId, t.getId())
                    .set(AiForecastTask::getStatus, "insufficient_data").set(AiForecastTask::getDataDays, dataDays)
                    .set(AiForecastTask::getResult, JsonUtil.toJson(result)).set(AiForecastTask::getFinishedAt, LocalDateTime.now())
                    .set(AiForecastTask::getError, null));
            return;
        }

        BigDecimal seasonFactor = configService.getDecimal(t.getTenantId(), TenantConfigService.AI_SEASON_FACTOR, BigDecimal.ONE);
        if (seasonFactor.compareTo(ZERO) <= 0) seasonFactor = BigDecimal.ONE;

        Model full = fit(dates, ys, ys.size() - 1, seasonFactor);

        // 回测最后 7 天
        int holdout = Math.min(7, ys.size() - 8);
        BigDecimal mae = null;
        BigDecimal mape = null;
        if (holdout >= 3) {
            int trainEnd = ys.size() - holdout - 1;
            Model m = fit(dates, ys, trainEnd, seasonFactor);
            BigDecimal sumAbs = ZERO;
            BigDecimal sumPct = ZERO;
            int pctCnt = 0;
            for (int i = trainEnd + 1; i < ys.size(); i++) {
                BigDecimal pred = m.forecast(dates.get(i));
                BigDecimal err = ys.get(i).subtract(pred).abs();
                sumAbs = sumAbs.add(err);
                if (ys.get(i).signum() > 0) {
                    sumPct = sumPct.add(err.divide(ys.get(i), 6, RoundingMode.HALF_UP));
                    pctCnt++;
                }
            }
            mae = sumAbs.divide(BigDecimal.valueOf(holdout), 4, RoundingMode.HALF_UP);
            if (pctCnt > 0) {
                mape = sumPct.divide(BigDecimal.valueOf(pctCnt), 6, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP);
            }
        }

        // 残差标准差 → 预测区间
        BigDecimal sumSq = ZERO;
        int rc = 0;
        for (int i = Math.max(0, ys.size() - 56); i < ys.size(); i++) {
            BigDecimal e = ys.get(i).subtract(full.forecast(dates.get(i)));
            sumSq = sumSq.add(e.multiply(e));
            rc++;
        }
        double sigma = rc > 0 ? Math.sqrt(sumSq.doubleValue() / rc) : 0;
        double z = 1.645;
        List<ForecastPoint> points = new ArrayList<>();
        BigDecimal totalForecast = ZERO;
        for (int d = 1; d <= t.getHorizonDays(); d++) {
            LocalDate date = today.plusDays(d);
            BigDecimal f = full.forecast(date).setScale(3, RoundingMode.HALF_UP);
            BigDecimal margin = BigDecimal.valueOf(z * sigma).setScale(3, RoundingMode.HALF_UP);
            BigDecimal lower = f.subtract(margin).max(ZERO).setScale(3, RoundingMode.HALF_UP);
            BigDecimal upper = f.add(margin).setScale(3, RoundingMode.HALF_UP);
            points.add(new ForecastPoint(date, f, lower, upper));
            totalForecast = totalForecast.add(f);
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("windowDays", hd);
        params.put("level", full.level);
        Map<String, Object> fw = new LinkedHashMap<>();
        for (int w = 1; w <= 7; w++) fw.put(String.valueOf(w), BigDecimal.valueOf(full.weekdayFactor[w]).setScale(4, RoundingMode.HALF_UP));
        params.put("weekdayFactors", fw);
        params.put("seasonFactor", seasonFactor);
        params.put("sigma", BigDecimal.valueOf(sigma).setScale(4, RoundingMode.HALF_UP));
        params.put("dataDays", dataDays);
        params.put("algorithm", "seasonal_wma");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", "基于近 " + hd + " 天历史销量（有效销售天数 " + dataDays + " 天）与周内季节性加权移动平均，未来 "
                + t.getHorizonDays() + " 天预计总销量 " + totalForecast.setScale(0, RoundingMode.HALF_UP).toPlainString() + " 件"
                + (mape != null ? "，回测 MAPE " + mape.toPlainString() + "%" : "") + "，结果仅供参考，请结合促销与节假日安排调整。");
        result.put("holdoutDays", holdout);
        result.put("points", points);
        result.put("history", historyList);
        result.put("params", params);

        taskMapper.update(null, new LambdaUpdateWrapper<AiForecastTask>().eq(AiForecastTask::getId, t.getId())
                .set(AiForecastTask::getStatus, "success").set(AiForecastTask::getDataDays, dataDays)
                .set(AiForecastTask::getMae, mae).set(AiForecastTask::getMape, mape)
                .set(AiForecastTask::getResult, JsonUtil.toJson(result))
                .set(AiForecastTask::getParams, JsonUtil.toJson(params))
                .set(AiForecastTask::getFinishedAt, LocalDateTime.now()).set(AiForecastTask::getError, null));
        notifyResult(t, true, null);
    }

    private void notifyResult(AiForecastTask t, boolean done, String error) {
        try {
            OrgStore store = storeMapper.selectById(t.getStoreId());
            ProdSku sku = skuMapper.selectById(t.getSkuId());
            Map<String, String> vars = new HashMap<>();
            vars.put("skuName", sku == null ? String.valueOf(t.getSkuId()) : sku.getName());
            vars.put("storeName", store == null ? "" : store.getName());
            vars.put("horizon", String.valueOf(t.getHorizonDays()));
            vars.put("error", error == null ? "" : error);
            if (t.getCreatedBy() != null && t.getCreatedBy() > 0) {
                notificationService.notifyUsers(t.getTenantId(), t.getStoreId(), List.of(t.getCreatedBy()),
                        done ? "forecast_done" : "forecast_failed", vars, "ai_forecast", t.getId());
            }
        } catch (Exception e) {
            log.warn("预测通知发送失败: {}", e.getMessage());
        }
    }
}
