package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

import java.math.BigDecimal;

public record CheckoutQuoteDto(
        String restaurantId,
        String restaurantName,
        Integer itemCount,
        BigDecimal itemSubtotal,
        BigDecimal taxAmount,
        BigDecimal discountAmount,
        BigDecimal deliveryFee,
        BigDecimal totalAmount,
        Double distanceKm
) {
}
