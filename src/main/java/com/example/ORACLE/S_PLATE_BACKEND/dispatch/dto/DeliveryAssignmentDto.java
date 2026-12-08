package com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto;

import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderItemDto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record DeliveryAssignmentDto(
        String id,
        String orderId,
        String orderNumber,
        String restaurantId,
        String restaurantName,
        String restaurantAddress,
        Double pickupLat,
        Double pickupLng,
        String deliveryAddress,
        Double deliveryLat,
        Double deliveryLng,
        String buyerName,
        String paymentMethod,
        BigDecimal orderTotal,
        String orderStatus,
        String deliveryPartnerId,
        Integer attemptNumber,
        BigDecimal distanceKm,
        Integer searchRadiusKm,
        String status,
        Instant offeredAt,
        Instant expiresAt,
        Instant respondedAt,
        Instant completedAt,
        String assignedByAdminId,
        BigDecimal estimatedPayout,
        List<OrderItemDto> items
) {
}
