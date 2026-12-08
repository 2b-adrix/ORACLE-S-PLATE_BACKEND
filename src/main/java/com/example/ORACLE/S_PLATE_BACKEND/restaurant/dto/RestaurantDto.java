package com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record RestaurantDto(
        String id,
        String ownerUserId,
        String cityId,
        String cityName,
        String name,
        String description,
        String address,
        Double lat,
        Double lng,
        String phone,
        String openingTime,
        String closingTime,
        String approvalStatus,
        Boolean isOnline,
        BigDecimal commissionRate,
        String documentUrl,
        Instant createdAt
) {
}
