package com.example.ORACLE.S_PLATE_BACKEND.security.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimitService rateLimitService;

    @Value("${app.rate-limit.auth-login-max:20}")
    private int authLoginMax;

    @Value("${app.rate-limit.auth-mutation-max:10}")
    private int authMutationMax;

    @Value("${app.rate-limit.delivery-otp-max:15}")
    private int deliveryOtpMax;

    @Value("${app.rate-limit.admin-max:120}")
    private int adminMax;

    public RateLimitInterceptor(RateLimitService rateLimitService) {
        this.rateLimitService = rateLimitService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String uri = request.getRequestURI();
        if (uri == null || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        Rule rule = resolveRule(uri);
        if (rule == null) {
            return true;
        }

        String actor = resolveActorKey(request, rule.useAuthenticatedActor());
        String bucketKey = rule.scope() + ":" + actor;
        RateLimitService.RateLimitDecision decision = rateLimitService.checkAndConsume(bucketKey, rule.maxAttempts());
        response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));

        if (!decision.allowed()) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            String body = "{\"timestamp\":\"" + Instant.now()
                    + "\",\"status\":429,\"error\":\"RATE_LIMIT_EXCEEDED\",\"message\":\"Too many requests. Please retry after "
                    + decision.retryAfterSeconds() + " seconds.\",\"path\":\"" + escapeJson(uri) + "\"}";
            response.getWriter().write(body);
            return false;
        }
        return true;
    }

    private Rule resolveRule(String uri) {
        if (uri.equals("/api/v1/auth/login") || uri.equals("/api/auth/login")) {
            return new Rule("auth-login", authLoginMax, false);
        }
        if (uri.startsWith("/api/v1/auth/") || uri.startsWith("/api/auth/")) {
            return new Rule("auth-action", authMutationMax, false);
        }
        if (uri.matches("^/api/v1/orders/[^/]+/delivery-otp$") || uri.matches("^/api/v1/delivery/orders/[^/]+/deliver$")) {
            return new Rule("delivery-otp", deliveryOtpMax, true);
        }
        if (uri.startsWith("/api/v1/admin/")) {
            return new Rule("admin-ops", adminMax, true);
        }
        return null;
    }

    private String resolveActorKey(HttpServletRequest request, boolean useAuthenticatedActor) {
        if (useAuthenticatedActor) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && auth.getName() != null && !"anonymousUser".equals(auth.getName())) {
                return "user:" + auth.getName();
            }
        }
        String forwardedFor = request.getHeader("X-Forwarded-For");
        String ip = (forwardedFor != null && !forwardedFor.isBlank())
                ? forwardedFor.split(",")[0].trim()
                : request.getRemoteAddr();
        return "ip:" + (ip == null || ip.isBlank() ? "unknown" : ip);
    }

    private String escapeJson(String input) {
        return input.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record Rule(String scope, int maxAttempts, boolean useAuthenticatedActor) {}
}
