package com.storepilot.common.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final AuthUserService authUserService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            try {
                Claims claims = jwtService.parse(token);
                Long userId = Long.valueOf(claims.getSubject());
                Long tenantId = claims.get("tid", Long.class);
                Integer tv = claims.get("tv", Integer.class);
                LoginUser user = authUserService.loadForAuth(userId, tv, tenantId);
                if (user != null) {
                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(user, null, Collections.emptyList());
                    auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                    if (!user.isPlatformAdmin() && isBlocked(user.getTenantStatus()) && !isAllowedWhenBlocked(request.getRequestURI())) {
                        writeBlocked(response, user);
                        return;
                    }
                }
            } catch (Exception e) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }

    private boolean isBlocked(String status) {
        return "suspended".equals(status) || "expired".equals(status) || "cancelled".equals(status);
    }

    private boolean isAllowedWhenBlocked(String uri) {
        if (uri == null) return false;
        return uri.startsWith("/api/v1/auth/") || uri.startsWith("/api/v1/health")
                || (uri.startsWith("/api/v1/tenant/info"));
    }

    private void writeBlocked(HttpServletResponse response, LoginUser user) throws IOException {
        String msg = "suspended".equals(user.getTenantStatus())
                ? "租户已被暂停使用，请联系平台管理员"
                : "租户订阅已到期，请续费或联系平台管理员";
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String body = "{\"code\":42300,\"message\":\"" + msg + "\",\"data\":null,\"timestamp\":" + System.currentTimeMillis() + "}";
        response.getWriter().write(body);
    }
}
