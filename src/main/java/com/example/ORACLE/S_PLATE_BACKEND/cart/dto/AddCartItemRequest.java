package com.example.ORACLE.S_PLATE_BACKEND.cart.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record AddCartItemRequest(
        @NotBlank(message = "foodItemId is required")
        String foodItemId,
        @Min(value = 1, message = "quantity must be at least 1")
        Integer quantity,
        Boolean replaceCart
) {
}
