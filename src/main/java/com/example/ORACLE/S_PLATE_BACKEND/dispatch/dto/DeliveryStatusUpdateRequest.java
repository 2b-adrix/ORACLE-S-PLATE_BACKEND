package com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto;

import jakarta.validation.constraints.NotNull;

public record DeliveryStatusUpdateRequest(
        @NotNull(message = "isOnline is required")
        Boolean isOnline,
        Double lat,
        Double lng,
        String cityId
) {
}
