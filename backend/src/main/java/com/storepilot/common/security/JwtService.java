package com.storepilot.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey key;
    private final long expiresSeconds;

    public JwtService(@Value("${storepilot.jwt.secret}") String secret,
                      @Value("${storepilot.jwt.expires-in:12h}") String expiresIn) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET 长度必须不少于 32 字节");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expiresSeconds = parseDuration(expiresIn);
    }

    public static long parseDuration(String s) {
        if (s == null || s.isBlank()) return 43200L;
        s = s.trim().toLowerCase();
        try {
            long n = Long.parseLong(s.replaceAll("[^0-9]", ""));
            if (s.endsWith("d")) return n * 86400L;
            if (s.endsWith("h")) return n * 3600L;
            if (s.endsWith("m")) return n * 60L;
            return n;
        } catch (Exception e) {
            return 43200L;
        }
    }

    public String generate(LoginUser user) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + expiresSeconds * 1000);
        return Jwts.builder()
                .subject(String.valueOf(user.getUserId()))
                .claim("tid", user.getTenantId())
                .claim("tv", user.getTokenVersion() == null ? 0 : user.getTokenVersion())
                .claim("adm", user.isPlatformAdmin())
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public long getExpiresSeconds() {
        return expiresSeconds;
    }
}
