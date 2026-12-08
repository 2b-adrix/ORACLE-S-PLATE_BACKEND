package com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto;

import java.time.Instant;

public record DeliveryProfileDto(
        String userId,
        String name,
        String email,
        String phone,
        String partnerCode,
        String cityId,
        String cityName,
        String vehicleType,
        String vehicleNumber,
        String licenseNumber,
        String kycStatus,
        Boolean isOnline,
        Double currentLat,
        Double currentLng,
        Instant lastLocationAt,
        Float rating,
        Integer totalDeliveries
) {
}
