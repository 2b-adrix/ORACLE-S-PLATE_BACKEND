package com.example.ORACLE.S_PLATE_BACKEND.payments.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateRazorpayOrderRequest(
        @NotBlank(message = "Order ID is required")
        String orderId
) {
}
