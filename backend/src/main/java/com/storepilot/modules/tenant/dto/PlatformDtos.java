package com.storepilot.modules.tenant.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public class PlatformDtos {

    public record PlanVO(Long id, String code, String name, String description, BigDecimal priceMonthly, BigDecimal priceYearly,
                         Integer trialDays, Integer maxStores, Integer maxUsers, List<String> features, Boolean isActive, Integer sort,
                         long tenantCount) {}

    public record PlatformDashboard(
            long totalTenants, long activeTenants, long trialTenants, long suspendedTenants, long expiredTenants,
            long totalStores, long totalUsers, long totalPlans, long activeSubscriptions,
            BigDecimal collectedRevenue, BigDecimal pendingRevenue, BigDecimal monthlyRecurring,
            List<Map<String, Object>> planDistribution, List<Map<String, Object>> recentTenants,
            List<Map<String, Object>> recentSubscriptions, List<Map<String, Object>> tenantGrowth) {}

    public record AuditLogVO(Long id, Long tenantId, String tenantName, Long userId, String username, String module, String action,
                             String summary, String method, String path, String targetType, String targetId, String detail,
                             String ip, Boolean success, LocalDateTime createdAt) {}
}
