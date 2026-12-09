package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderDto(
        String id,
        String orderNumber,
        String userId,
        String userName,
        String restaurantId,
        String restaurantName,
        String cityId,
        String address,
        Double deliveryLat,
        Double deliveryLng,
        Double pickupLat,
        Double pickupLng,
        String paymentMethod,
        String paymentStatus,
        String codCollectionStatus,
        String status,
        BigDecimal itemSubtotal,
        BigDecimal taxAmount,
        BigDecimal discountAmount,
        BigDecimal deliveryFee,
        BigDecimal totalAmount,
        String deliveryPersonId,
        String deliveryPersonName,
        Integer estimatedPrepMinutes,
        String rejectionReason,
        Boolean dispatchAlert,
        Instant placedAt,
        Instant deliveredAt,
        Long timestamp,
        List<OrderItemDto> items,
        List<OrderStatusHistoryDto> timeline,
        String deliveryOtp
) {
}
