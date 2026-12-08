package com.example.ORACLE.S_PLATE_BACKEND.tracking.dto;

import java.time.Instant;

public record OrderTrackingDto(
        String orderId,
        String orderNumber,
        String status,
        String restaurantName,
        Double pickupLat,
        Double pickupLng,
        Double deliveryLat,
        Double deliveryLng,
        String deliveryPersonId,
        String deliveryPersonName,
        String deliveryPersonPhone,
        Double driverLat,
        Double driverLng,
        Instant driverLocationUpdatedAt,
        boolean dispatchAlert
) {}
