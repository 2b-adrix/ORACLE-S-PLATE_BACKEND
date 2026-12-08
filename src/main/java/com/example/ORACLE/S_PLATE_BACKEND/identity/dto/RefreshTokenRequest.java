package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import jakarta.validation.constraints.NotBlank;

public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken,
        String deviceInfo
) {
}
