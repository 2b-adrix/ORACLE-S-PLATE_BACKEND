package com.example.ORACLE.S_PLATE_BACKEND.notifications.dto;

import jakarta.validation.constraints.NotBlank;

public record RegisterFcmTokenRequest(
        @NotBlank String token,
        String appFlavor
) {}
