package com.storepilot.modules.tenant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.storepilot.common.redis.RedisService;
import com.storepilot.common.util.JsonUtil;
import com.storepilot.modules.system.entity.SysConfig;
import com.storepilot.modules.system.mapper.SysConfigMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 租户级业务配置（集中管理，避免魔法值散落各处）。
 * 默认值：禁止负库存、AI 补货参数、积分抵扣比例。
 */
@Service
@RequiredArgsConstructor
public class TenantConfigService {

    public static final String ALLOW_NEGATIVE_STOCK = "allow_negative_stock";
    public static final String AI_LEAD_DAYS = "ai_lead_days";
    public static final String AI_REVIEW_DAYS = "ai_review_days";
    public static final String AI_SAFETY_DAYS = "ai_safety_days";
    public static final String AI_SEASON_FACTOR = "ai_season_factor";
    public static final String POINTS_REDEEM_RATE = "points_redeem_rate";
    public static final String LOW_STOCK_DEFAULT_MIN = "low_stock_default_min";

    private static final Map<String, String> DEFAULTS = Map.of(
            ALLOW_NEGATIVE_STOCK, "false",
            AI_LEAD_DAYS, "7",
            AI_REVIEW_DAYS, "3",
            AI_SAFETY_DAYS, "3",
            AI_SEASON_FACTOR, "1.0",
            POINTS_REDEEM_RATE, "100",
            LOW_STOCK_DEFAULT_MIN, "5"
    );

    private final SysConfigMapper configMapper;
    private final RedisService redis;

    public Map<String, String> all(Long tenantId) {
        String cacheKey = "sp:cfg:" + tenantId;
        String cached = redis.get(cacheKey);
        Map<String, String> result = new LinkedHashMap<>(DEFAULTS);
        if (cached != null) {
            result.putAll(JsonUtil.toMap(cached).entrySet().stream()
                    .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> String.valueOf(e.getValue()))));
            return result;
        }
        List<SysConfig> rows = configMapper.selectList(new LambdaQueryWrapper<SysConfig>().eq(SysConfig::getTenantId, tenantId));
        Map<String, Object> custom = new LinkedHashMap<>();
        for (SysConfig row : rows) {
            result.put(row.getConfigKey(), row.getConfigValue());
            custom.put(row.getConfigKey(), row.getConfigValue());
        }
        redis.set(cacheKey, JsonUtil.toJson(custom), 60);
        return result;
    }

    public String get(Long tenantId, String key) {
        return all(tenantId).getOrDefault(key, DEFAULTS.getOrDefault(key, ""));
    }

    public boolean getBool(Long tenantId, String key) {
        return "true".equalsIgnoreCase(get(tenantId, key));
    }

    public int getInt(Long tenantId, String key, int def) {
        try {
            return Integer.parseInt(get(tenantId, key));
        } catch (Exception e) {
            return def;
        }
    }

    public BigDecimal getDecimal(Long tenantId, String key, BigDecimal def) {
        try {
            return new BigDecimal(get(tenantId, key));
        } catch (Exception e) {
            return def;
        }
    }

    public boolean allowNegativeStock(Long tenantId) {
        return getBool(tenantId, ALLOW_NEGATIVE_STOCK);
    }

    @Transactional(rollbackFor = Exception.class)
    public void setBatch(Long tenantId, Map<String, String> values) {
        if (values == null) return;
        for (Map.Entry<String, String> e : values.entrySet()) {
            String key = e.getKey();
            if (!DEFAULTS.containsKey(key)) continue;
            String value = e.getValue() == null ? "" : e.getValue().trim();
            SysConfig existing = configMapper.selectOne(new LambdaQueryWrapper<SysConfig>()
                    .eq(SysConfig::getTenantId, tenantId).eq(SysConfig::getConfigKey, key));
            if (existing == null) {
                SysConfig c = new SysConfig();
                c.setTenantId(tenantId);
                c.setConfigKey(key);
                c.setConfigValue(value);
                configMapper.insert(c);
            } else {
                existing.setConfigValue(value);
                configMapper.updateById(existing);
            }
        }
        redis.delete("sp:cfg:" + tenantId);
    }

    public Map<String, String> defaults() {
        return new LinkedHashMap<>(DEFAULTS);
    }
}
