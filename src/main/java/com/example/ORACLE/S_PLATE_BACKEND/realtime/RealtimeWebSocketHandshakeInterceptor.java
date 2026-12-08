package com.example.ORACLE.S_PLATE_BACKEND.realtime;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.AccountStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.security.JwtUtil;
import io.jsonwebtoken.Claims;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class RealtimeWebSocketHandshakeInterceptor implements HandshakeInterceptor {

    public static final String ATTR_USER_ID = "wsUserId";
    public static final String ATTR_ROLES = "wsRoles";

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;

    public RealtimeWebSocketHandshakeInterceptor(JwtUtil jwtUtil,
                                                 UserRepository userRepository,
                                                 UserRoleRepository userRoleRepository) {
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request,
                                   ServerHttpResponse response,
                                   WebSocketHandler wsHandler,
                                   Map<String, Object> attributes) {
        String token = extractBearerOrQueryToken(request);
        if (token == null || token.isBlank() || !jwtUtil.isTokenValid(token)) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        try {
            Claims claims = jwtUtil.extractAllClaims(token);
            String userId = claims.getSubject();
            if (userId == null || userId.isBlank()) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            User user = userRepository.findById(userId).orElse(null);
            if (user == null || AccountStatus.SUSPENDED.name().equalsIgnoreCase(user.getAccountStatus())
                    || AccountStatus.DEACTIVATED.name().equalsIgnoreCase(user.getAccountStatus())) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }

            List<String> approvedRoles = userRoleRepository.findByUserId(userId).stream()
                    .filter(r -> RoleApprovalStatus.APPROVED.name().equalsIgnoreCase(r.getApprovalStatus()))
                    .map(UserRole::getRole)
                    .map(r -> r.toUpperCase(Locale.ROOT))
                    .toList();

            attributes.put(ATTR_USER_ID, userId);
            attributes.put(ATTR_ROLES, approvedRoles);
            return true;
        } catch (Exception ex) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request,
                               ServerHttpResponse response,
                               WebSocketHandler wsHandler,
                               Exception exception) {
        // No-op
    }

    private String extractBearerOrQueryToken(ServerHttpRequest request) {
        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim();
        }
        return UriComponentsBuilder.fromUri(request.getURI()).build()
                .getQueryParams()
                .getFirst("token");
    }
}
