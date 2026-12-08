package com.example.ORACLE.S_PLATE_BACKEND.identity.controller;

import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthV1Controller {

    private final AuthService authService;

    public AuthV1Controller(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponseDto> register(@Valid @RequestBody RegisterRequest request,
                                                    HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.register(request, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponseDto> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponseDto> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(@RequestBody(required = false) LogoutRequest request,
                                                      Authentication auth) {
        authService.logout(auth.getName(), request);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }

    @PostMapping("/roles/request")
    public ResponseEntity<UserDto> requestRole(@Valid @RequestBody RoleRequest request,
                                               Authentication auth) {
        return ResponseEntity.ok(authService.requestAdditionalRole(auth.getName(), request));
    }
}
