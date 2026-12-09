package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Valid email address is required")
        String email
) {}
