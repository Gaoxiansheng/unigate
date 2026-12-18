package io.unigate.security;

import java.io.IOException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.unigate.model.entity.ApiKey;
import io.unigate.repository.ApiKeyRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** 数据面鉴权：校验 sk-ug-* 密钥（Authorization Bearer 或 x-api-key）。 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class ApiKeyAuthFilter extends OncePerRequestFilter {
    private final ApiKeyRepository repo;
    private final ObjectMapper mapper;

    public static final String ATTR_KEY = "unigate.apikey";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        // 仅保护 /v1/* 数据面接口；/health、管理面、静态页面放行
        return !req.getRequestURI().startsWith("/v1/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws ServletException, IOException {
        String token = extract(req);
        if (!StringUtils.hasText(token)) {
            deny(resp, "缺少 API Key");
            return;
        }
        ApiKey key = repo.findByToken(token).orElse(null);
        if (key == null || !key.isEnabled()) {
            deny(resp, "无效或已禁用的 API Key");
            return;
        }
        if (key.getQuota() >= 0 && key.getUsed() >= key.getQuota()) {
            deny(resp, "API Key 配额已用尽");
            return;
        }
        req.setAttribute(ATTR_KEY, key);
        chain.doFilter(req, resp);
    }

    private String extract(HttpServletRequest req) {
        String auth = req.getHeader("Authorization");
        if (StringUtils.hasText(auth) && auth.toLowerCase().startsWith("bearer ")) return auth.substring(7).trim();
        String x = req.getHeader("x-api-key");
        return StringUtils.hasText(x) ? x.trim() : null;
    }

    private void deny(HttpServletResponse resp, String msg) throws IOException {
        resp.setStatus(HttpStatus.UNAUTHORIZED.value());
        resp.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(resp.getOutputStream(), java.util.Map.of("error", java.util.Map.of("message", msg, "type", "authentication_error")));
    }
}
