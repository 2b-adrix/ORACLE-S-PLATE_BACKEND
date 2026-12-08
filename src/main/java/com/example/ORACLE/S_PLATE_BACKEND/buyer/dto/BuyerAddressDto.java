package com.example.ORACLE.S_PLATE_BACKEND.buyer.dto;

import java.time.Instant;

public record BuyerAddressDto(
        String id,
        String cityId,
        String cityName,
        String label,
        String addressLine,
        String landmark,
        Double lat,
        Double lng,
        Boolean isDefault,
        Instant createdAt
) {
}
