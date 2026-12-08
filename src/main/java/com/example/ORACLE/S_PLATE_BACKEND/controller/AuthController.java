package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.AuthResponseDto;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.LoginRequest;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.RegisterRequest;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UserDto;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.AuthService;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.UserAccountService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final UserAccountService userAccountService;

    public AuthController(AuthService authService, UserAccountService userAccountService) {
        this.authService = authService;
        this.userAccountService = userAccountService;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponseDto> signup(@RequestBody Map<String, String> body,
                                                  HttpServletRequest httpRequest) {
        RegisterRequest req = new RegisterRequest(
                body.getOrDefault("name", ""),
                body.getOrDefault("email", ""),
                body.getOrDefault("password", ""),
                body.get("role"),
                body.get("phone"),
                body.get("cityId"),
                body.get("businessName"),
                body.get("vehicleType"),
                body.get("vehicleNumber"),
                body.get("licenseNumber"),
                body.get("deviceInfo")
        );
        // Validate manually if empty fields were submitted via raw Map
        if (req.name().isBlank() || req.email().isBlank() || req.password().length() < 6) {
            throw new com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Name, valid email, and password (min 6 chars) are required"
            );
        }
        return ResponseEntity.ok(authService.register(req, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponseDto> login(@RequestBody Map<String, String> loginRequest) {
        LoginRequest req = new LoginRequest(
                loginRequest.getOrDefault("email", ""),
                loginRequest.getOrDefault("password", ""),
                loginRequest.get("role"),
                loginRequest.get("deviceInfo")
        );
        if (req.email().isBlank() || req.password().isBlank()) {
            throw new com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Email and password are required"
            );
        }
        return ResponseEntity.ok(authService.login(req));
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> getCurrentUser(Authentication auth) {
        return ResponseEntity.ok(userAccountService.getProfile(auth.getName()));
    }
}
