package com.storepilot.modules.marketing.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.common.api.PageQuery;
import com.storepilot.common.api.PageResult;
import com.storepilot.common.security.Audit;
import com.storepilot.common.security.RequirePermission;
import com.storepilot.modules.marketing.dto.MarketingDtos.*;
import com.storepilot.modules.marketing.service.MarketingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "会员营销")
@RestController
@RequestMapping("/api/v1/marketing")
@RequiredArgsConstructor
public class MarketingController {

    private final MarketingService marketingService;

    // ---------- 优惠券 ----------

    @Operation(summary = "优惠券列表")
    @GetMapping("/coupons")
    @RequirePermission("marketing:view")
    public ApiResponse<PageResult<CouponVO>> coupons(@RequestParam(required = false) String keyword,
                                                     @RequestParam(required = false) String status,
                                                     @RequestParam(required = false) String type, PageQuery pq) {
        return ApiResponse.ok(marketingService.listCoupons(keyword, status, type, pq));
    }

    @Operation(summary = "新建优惠券")
    @PostMapping("/coupons")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "新建优惠券")
    public ApiResponse<CouponVO> createCoupon(@Valid @RequestBody CouponReq req) {
        return ApiResponse.ok(marketingService.saveCoupon(null, req));
    }

    @Operation(summary = "编辑优惠券")
    @PutMapping("/coupons/{id}")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "编辑优惠券")
    public ApiResponse<CouponVO> updateCoupon(@PathVariable Long id, @Valid @RequestBody CouponReq req) {
        return ApiResponse.ok(marketingService.saveCoupon(id, req));
    }

    @Operation(summary = "删除优惠券")
    @DeleteMapping("/coupons/{id}")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "删除优惠券")
    public ApiResponse<Void> deleteCoupon(@PathVariable Long id) {
        marketingService.deleteCoupon(id);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "向会员发券")
    @PostMapping("/coupons/{id}/grants")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "发放优惠券")
    public ApiResponse<List<GrantVO>> grant(@PathVariable Long id, @Valid @RequestBody GrantReq req) {
        return ApiResponse.ok(marketingService.grant(id, req));
    }

    @Operation(summary = "券码发放记录")
    @GetMapping("/grants")
    @RequirePermission("marketing:view")
    public ApiResponse<PageResult<GrantVO>> grants(@RequestParam(required = false) Long couponId,
                                                   @RequestParam(required = false) Long memberId,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String keyword, PageQuery pq) {
        return ApiResponse.ok(marketingService.listGrants(couponId, memberId, status, keyword, pq));
    }

    @Operation(summary = "撤销未使用的优惠券")
    @PostMapping("/grants/{id}/revoke")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "撤销优惠券")
    public ApiResponse<GrantVO> revoke(@PathVariable Long id) {
        return ApiResponse.ok(marketingService.revokeGrant(id));
    }

    @Operation(summary = "会员可用优惠券")
    @GetMapping("/members/{memberId}/coupons")
    @RequirePermission("marketing:view")
    public ApiResponse<List<GrantVO>> memberCoupons(@PathVariable Long memberId) {
        return ApiResponse.ok(marketingService.memberCoupons(memberId));
    }

    // ---------- 促销活动 ----------

    @Operation(summary = "促销活动列表")
    @GetMapping("/promotions")
    @RequirePermission("marketing:view")
    public ApiResponse<PageResult<PromotionVO>> promotions(@RequestParam(required = false) String keyword,
                                                           @RequestParam(required = false) String status,
                                                           @RequestParam(required = false) String type, PageQuery pq) {
        return ApiResponse.ok(marketingService.listPromotions(keyword, status, type, pq));
    }

    @Operation(summary = "新建促销活动")
    @PostMapping("/promotions")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "新建促销活动")
    public ApiResponse<PromotionVO> createPromotion(@Valid @RequestBody PromotionReq req) {
        return ApiResponse.ok(marketingService.savePromotion(null, req));
    }

    @Operation(summary = "编辑促销活动")
    @PutMapping("/promotions/{id}")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "编辑促销活动")
    public ApiResponse<PromotionVO> updatePromotion(@PathVariable Long id, @Valid @RequestBody PromotionReq req) {
        return ApiResponse.ok(marketingService.savePromotion(id, req));
    }

    @Operation(summary = "删除促销活动")
    @DeleteMapping("/promotions/{id}")
    @RequirePermission("marketing:manage")
    @Audit(module = "marketing", action = "删除促销活动")
    public ApiResponse<Void> deletePromotion(@PathVariable Long id) {
        marketingService.deletePromotion(id);
        return ApiResponse.ok(null);
    }
}
