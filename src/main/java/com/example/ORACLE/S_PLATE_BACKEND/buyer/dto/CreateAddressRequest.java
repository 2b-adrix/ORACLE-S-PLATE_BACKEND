package com.example.ORACLE.S_PLATE_BACKEND.buyer.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateAddressRequest(
        String cityId,
        @NotBlank(message = "Label is required")
        String label,
        @NotBlank(message = "Address line is required")
        String addressLine,
        String landmark,
        Double lat,
        Double lng,
        Boolean isDefault
) {
}
