package com.example.ORACLE.S_PLATE_BACKEND.cart.dto;

import java.math.BigDecimal;

public record CartItemDto(
        String id,
        String foodItemId,
        String restaurantId,
        String name,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal lineTotal,
        String imageUrl
) {
}
