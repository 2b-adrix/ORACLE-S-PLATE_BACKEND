package com.example.ORACLE.S_PLATE_BACKEND.cart.dto;

import java.math.BigDecimal;
import java.util.List;

public record CartDto(
        String cartId,
        String restaurantId,
        String restaurantName,
        List<CartItemDto> items,
        Integer totalQuantity,
        BigDecimal itemSubtotal
) {
}
