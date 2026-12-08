package com.example.ORACLE.S_PLATE_BACKEND.security;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.AccountStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleType;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;

    public JwtAuthFilter(JwtUtil jwtUtil,
                         UserRepository userRepository,
                         UserRoleRepository userRoleRepository) {
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            if (jwtUtil.isTokenValid(token)) {
                String userId = jwtUtil.extractUserId(token);
                Optional<User> userOpt = userRepository.findById(userId);
                if (userOpt.isPresent()) {
                    User user = userOpt.get();
                    String acctStatus = user.getAccountStatus();
                    boolean active = acctStatus == null || AccountStatus.ACTIVE.name().equalsIgnoreCase(acctStatus);
                    if (active) {
                        List<UserRole> dbRoles = userRoleRepository.findByUserId(userId);
                        List<SimpleGrantedAuthority> authorities;
                        if (!dbRoles.isEmpty()) {
                            authorities = dbRoles.stream()
                                    .filter(r -> RoleApprovalStatus.APPROVED.name().equalsIgnoreCase(r.getApprovalStatus()))
                                    .map(r -> new SimpleGrantedAuthority("ROLE_" + r.getRole().toUpperCase()))
                                    .toList();
                        } else {
                            RoleType legacyRole = RoleType.fromStringOrNull(user.getRole());
                            boolean approved = user.getStatus() == null
                                    || "approved".equalsIgnoreCase(user.getStatus());
                            authorities = (legacyRole != null && approved)
                                    ? List.of(new SimpleGrantedAuthority(legacyRole.authority()))
                                    : List.of();
                        }

                        if (!authorities.isEmpty()) {
                            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                                    userId, null, authorities
                            );
                            SecurityContextHolder.getContext().setAuthentication(auth);
                        }
                    }
                }
            }
        }

        filterChain.doFilter(request, response);
    }
}
