package com.example.ORACLE.S_PLATE_BACKEND.payments.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

public record RefundRequest(
        @NotBlank(message = "Order ID is required")
        String orderId,
        @DecimalMin(value = "0.01", message = "Refund amount must be positive")
        BigDecimal amount,
        String reason
) {
}
