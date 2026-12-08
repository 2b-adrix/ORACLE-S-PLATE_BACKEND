package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

import jakarta.validation.constraints.NotBlank;

public record PlaceOrderRequest(
        String addressId,
        String addressLine,
        String cityId,
        Double deliveryLat,
        Double deliveryLng,
        @NotBlank(message = "paymentMethod is required")
        String paymentMethod,
        String note
) {
}
