package com.example.ORACLE.S_PLATE_BACKEND.cart.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateCartItemRequest(
        @NotNull(message = "quantity is required")
        Integer quantity
) {
}
