package com.example.ORACLE.S_PLATE_BACKEND.payments.dto;

import java.math.BigDecimal;

public record RazorpayOrderResponse(
        String paymentId,
        String orderId,
        String gatewayOrderId,
        BigDecimal amount,
        long amountPaise,
        String currency,
        String keyId,
        String status
) {
}
