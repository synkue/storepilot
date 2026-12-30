package com.storepilot.modules.ai.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.ai.dto.AiDtos.*;
import com.storepilot.modules.ai.entity.AiQueryLog;
import com.storepilot.modules.ai.mapper.AiQueryLogMapper;
import com.storepilot.modules.ai.service.AiAnalysisService;
import com.storepilot.modules.ai.service.AiQueryService;
import com.storepilot.modules.ai.service.ForecastService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "AI 智能经营中心")
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiAnalysisService analysisService;
    private final ForecastService forecastService;
    private final AiQueryService queryService;
    private final AiQueryLogMapper queryLogMapper;

    // ---------- 补货 / 滞销建议 ----------

    @Operation(summary = "生成补货与滞销建议（按门店重新分析）")
    @PostMapping("/replenish/generate")
    @RequirePermission("ai:use")
    @Audit(module = "ai", action = "生成补货与滞销建议")
    public ApiResponse<GenerateResult> generate(@Valid @RequestBody GenerateReq req) {
        return ApiResponse.ok(analysisService.generate(req.storeId()));
    }

    @Operation(summary = "补货/滞销建议列表")
    @GetMapping("/replenish")
    @RequirePermission("ai:use")
    public ApiResponse<PageResult<RecoVO>> list(@RequestParam(required = false) Long storeId,
                                                @RequestParam(required = false) String type,
                                                @RequestParam(required = false) String status,
                                                @RequestParam(required = false) String keyword, PageQuery pq) {
        return ApiResponse.ok(analysisService.list(storeId, type, status, keyword, pq));
    }

    @Operation(summary = "建议详情")
    @GetMapping("/replenish/{id}")
    @RequirePermission("ai:use")
    public ApiResponse<RecoVO> get(@PathVariable Long id) {
        return ApiResponse.ok(analysisService.get(id));
    }

    @Operation(summary = "采纳补货建议（生成采购草稿，source=ai_replenish）")
    @PostMapping("/replenish/accept")
    @RequirePermission("ai:use")
    @Audit(module = "ai", action = "采纳补货建议生成采购单")
    public ApiResponse<AcceptResultVO> accept(@Valid @RequestBody AcceptReq req) {
        return ApiResponse.ok(analysisService.accept(req));
    }

    @Operation(summary = "忽略建议")
    @PostMapping("/replenish/{id}/dismiss")
    @RequirePermission("ai:use")
    @Audit(module = "ai", action = "忽略 AI 建议")
    public ApiResponse<Void> dismiss(@PathVariable Long id, @RequestBody(required = false) DismissReq req) {
        analysisService.dismiss(id, req == null ? null : req.reason());
        return ApiResponse.ok(null);
    }

    // ---------- 销量预测 ----------

    @Operation(summary = "创建销量预测任务（异步入队）")
    @PostMapping("/forecast")
    @RequirePermission("ai:use")
    @Audit(module = "ai", action = "创建销量预测任务")
    public ApiResponse<ForecastTaskVO> createForecast(@Valid @RequestBody ForecastReq req) {
        return ApiResponse.ok(forecastService.createTask(req));
    }

    @Operation(summary = "销量预测任务列表")
    @GetMapping("/forecast/tasks")
    @RequirePermission("ai:use")
    public ApiResponse<PageResult<ForecastTaskVO>> tasks(@RequestParam(required = false) Long storeId,
                                                         @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(forecastService.listTasks(storeId, status, pq));
    }

    @Operation(summary = "销量预测任务详情")
    @GetMapping("/forecast/tasks/{id}")
    @RequirePermission("ai:use")
    public ApiResponse<ForecastTaskVO> task(@PathVariable Long id) {
        return ApiResponse.ok(forecastService.getTask(id));
    }

    // ---------- 智能问数 ----------

    @Operation(summary = "智能问数（白名单意图，自然语言查询经营数据）")
    @PostMapping("/query")
    @RequirePermission("ai:use")
    @Audit(module = "ai", action = "智能问数")
    public ApiResponse<QueryVO> query(@Valid @RequestBody QueryReq req) {
        return ApiResponse.ok(queryService.ask(req.question(), req.storeId()));
    }

    @Operation(summary = "示例问题")
    @GetMapping("/query/suggestions")
    @RequirePermission("ai:use")
    public ApiResponse<List<SuggestionVO>> suggestions() {
        return ApiResponse.ok(AiQueryService.SUGGESTIONS.stream().map(s -> new SuggestionVO(s[0], s[1])).toList());
    }

    @Operation(summary = "我的提问记录")
    @GetMapping("/query/logs")
    @RequirePermission("ai:use")
    public ApiResponse<PageResult<AiQueryLog>> logs(PageQuery pq) {
        Long tenantId = AuthContext.requireTenantId();
        Page<AiQueryLog> page = queryLogMapper.selectPage(new Page<>(pq.safePage(), pq.safePageSize()),
                new LambdaQueryWrapper<AiQueryLog>().eq(AiQueryLog::getTenantId, tenantId).orderByDesc(AiQueryLog::getId));
        return ApiResponse.ok(PageResult.of(page));
    }
}
