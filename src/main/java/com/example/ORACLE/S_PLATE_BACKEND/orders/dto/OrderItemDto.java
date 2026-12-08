package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

import java.math.BigDecimal;

public record OrderItemDto(
        String id,
        String foodItemId,
        String restaurantId,
        String name,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        String imageUrl
) {
}
