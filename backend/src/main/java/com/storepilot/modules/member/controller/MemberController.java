package com.storepilot.modules.member.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.member.dto.MemberDtos.*;
import com.storepilot.modules.member.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "会员管理")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    // ---------- 等级 ----------

    @Operation(summary = "会员等级列表")
    @GetMapping("/members/levels")
    @RequirePermission("member:view")
    public ApiResponse<List<LevelVO>> levels() {
        return ApiResponse.ok(memberService.levels());
    }

    @Operation(summary = "新建会员等级")
    @PostMapping("/members/levels")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "新建会员等级")
    public ApiResponse<LevelVO> createLevel(@Valid @RequestBody LevelReq req) {
        return ApiResponse.ok(memberService.saveLevel(null, req));
    }

    @Operation(summary = "编辑会员等级")
    @PutMapping("/members/levels/{id}")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "编辑会员等级")
    public ApiResponse<LevelVO> updateLevel(@PathVariable Long id, @Valid @RequestBody LevelReq req) {
        return ApiResponse.ok(memberService.saveLevel(id, req));
    }

    @Operation(summary = "删除会员等级")
    @DeleteMapping("/members/levels/{id}")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "删除会员等级")
    public ApiResponse<Void> deleteLevel(@PathVariable Long id) {
        memberService.deleteLevel(id);
        return ApiResponse.ok(null);
    }

    // ---------- 会员 ----------

    @Operation(summary = "会员列表")
    @GetMapping("/members")
    @RequirePermission("member:view")
    public ApiResponse<PageResult<MemberVO>> members(@RequestParam(required = false) String keyword,
                                                     @RequestParam(required = false) Long levelId,
                                                     @RequestParam(required = false) String status, PageQuery pq) {
        return ApiResponse.ok(memberService.listMembers(keyword, levelId, status, pq));
    }

    @Operation(summary = "POS 会员快速检索")
    @GetMapping("/members/lookup")
    @RequirePermission("member:view")
    public ApiResponse<List<MemberVO>> lookup(@RequestParam(required = false) String keyword) {
        return ApiResponse.ok(memberService.lookup(keyword));
    }

    @Operation(summary = "会员详情")
    @GetMapping("/members/{id}")
    @RequirePermission("member:view")
    public ApiResponse<MemberVO> getMember(@PathVariable Long id) {
        return ApiResponse.ok(memberService.getMember(id));
    }

    @Operation(summary = "新建会员")
    @PostMapping("/members")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "新建会员")
    public ApiResponse<MemberVO> createMember(@Valid @RequestBody MemberReq req) {
        return ApiResponse.ok(memberService.createMember(req));
    }

    @Operation(summary = "编辑会员")
    @PutMapping("/members/{id}")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "编辑会员")
    public ApiResponse<MemberVO> updateMember(@PathVariable Long id, @Valid @RequestBody MemberReq req) {
        return ApiResponse.ok(memberService.updateMember(id, req));
    }

    @Operation(summary = "启用/停用会员")
    @PutMapping("/members/{id}/status")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "修改会员状态")
    public ApiResponse<MemberVO> updateStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        return ApiResponse.ok(memberService.updateStatus(id, req.status()));
    }

    @Operation(summary = "调整积分")
    @PostMapping("/members/{id}/points/adjust")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "调整会员积分")
    public ApiResponse<MemberVO> adjustPoints(@PathVariable Long id, @Valid @RequestBody PointsAdjustReq req) {
        return ApiResponse.ok(memberService.adjustPoints(id, req));
    }

    @Operation(summary = "调整储值余额")
    @PostMapping("/members/{id}/balance/adjust")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "调整会员储值余额")
    public ApiResponse<MemberVO> adjustBalance(@PathVariable Long id, @Valid @RequestBody BalanceAdjustReq req) {
        return ApiResponse.ok(memberService.adjustBalance(id, req));
    }

    @Operation(summary = "储值充值")
    @PostMapping("/members/{id}/recharge")
    @RequirePermission("member:manage")
    @Audit(module = "member", action = "会员储值充值")
    public ApiResponse<MemberVO> recharge(@PathVariable Long id, @Valid @RequestBody RechargeReq req) {
        return ApiResponse.ok(memberService.recharge(id, req));
    }

    @Operation(summary = "积分流水")
    @GetMapping("/members/{id}/points/logs")
    @RequirePermission("member:view")
    public ApiResponse<PageResult<PointsLogVO>> pointsLogs(@PathVariable Long id, PageQuery pq) {
        return ApiResponse.ok(memberService.pointsLogs(id, pq));
    }

    @Operation(summary = "储值流水")
    @GetMapping("/members/{id}/balance/logs")
    @RequirePermission("member:view")
    public ApiResponse<PageResult<BalanceLogVO>> balanceLogs(@PathVariable Long id, PageQuery pq) {
        return ApiResponse.ok(memberService.balanceLogs(id, pq));
    }
}
