package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import jakarta.validation.constraints.NotBlank;

public record DeleteAccountRequest(
        @NotBlank(message = "Password is required to confirm account deletion")
        String password,
        String reason
) {}
