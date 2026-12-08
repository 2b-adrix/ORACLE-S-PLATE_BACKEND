package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Size(max = 120, message = "Name must be at most 120 characters")
        String name,
        @Size(max = 32, message = "Phone must be at most 32 characters")
        String phone,
        @Size(max = 500, message = "Profile image URL too long")
        String profileImage
) {
}
