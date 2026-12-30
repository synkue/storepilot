package com.storepilot.common.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginUser {
    private Long userId;
    private Long tenantId;
    private String username;
    private String name;
    private String phone;
    private boolean platformAdmin;
    private Set<String> permissions = new LinkedHashSet<>();
    private String dataScope;
    private List<Long> storeIds = new ArrayList<>();
    private Long defaultStoreId;
    private Integer tokenVersion;
    private boolean mustChangePassword;
    private String tenantName;
    private String tenantStatus;
    private LocalDateTime planExpiresAt;
    private String roleNames;

    public boolean hasPermission(String code) {
        return platformAdmin || (permissions != null && (permissions.contains("*") || permissions.contains(code)));
    }

    public boolean allStores() {
        if (platformAdmin) return true;
        return "all".equalsIgnoreCase(dataScope) || (permissions != null && permissions.contains("*"));
    }
}
