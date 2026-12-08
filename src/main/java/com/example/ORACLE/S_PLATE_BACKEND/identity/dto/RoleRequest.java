package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import jakarta.validation.constraints.NotBlank;

public record RoleRequest(
        @NotBlank(message = "Role is required")
        String role,
        String cityId,
        String businessName,
        String vehicleType,
        String vehicleNumber,
        String licenseNumber
) {
}
