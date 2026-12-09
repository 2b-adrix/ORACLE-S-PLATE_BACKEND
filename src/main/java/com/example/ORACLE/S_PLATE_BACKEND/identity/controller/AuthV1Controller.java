package com.example.ORACLE.S_PLATE_BACKEND.identity.controller;

import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.AccountLifecycleService;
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
    private final AccountLifecycleService accountLifecycleService;

    public AuthV1Controller(AuthService authService,
                            AccountLifecycleService accountLifecycleService) {
        this.authService = authService;
        this.accountLifecycleService = accountLifecycleService;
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

    @PostMapping("/google")
    public ResponseEntity<AuthResponseDto> loginWithGoogle(@Valid @RequestBody GoogleAuthRequest request,
                                                           HttpServletRequest httpRequest) {
        return ResponseEntity.ok(accountLifecycleService.loginWithGoogle(request, httpRequest.getRemoteAddr()));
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

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request,
                                                              HttpServletRequest httpRequest) {
        accountLifecycleService.requestPasswordReset(request.email(), httpRequest.getRemoteAddr());
        return ResponseEntity.ok(Map.of(
                "message",
                "If an account exists for that email, password reset instructions have been sent."
        ));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                                             HttpServletRequest httpRequest) {
        accountLifecycleService.resetPassword(request, httpRequest.getRemoteAddr());
        return ResponseEntity.ok(Map.of("message", "Password has been reset successfully. Please log in again."));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Map<String, String>> verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
                                                           HttpServletRequest httpRequest) {
        accountLifecycleService.verifyEmail(request.token(), httpRequest.getRemoteAddr());
        return ResponseEntity.ok(Map.of("message", "Email address verified successfully."));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Map<String, String>> resendVerification(Authentication auth) {
        accountLifecycleService.resendVerification(auth.getName());
        return ResponseEntity.ok(Map.of("message", "Verification email sent."));
    }

    @PostMapping("/roles/request")
    public ResponseEntity<UserDto> requestRole(@Valid @RequestBody RoleRequest request,
                                               Authentication auth) {
        return ResponseEntity.ok(authService.requestAdditionalRole(auth.getName(), request));
    }
}
