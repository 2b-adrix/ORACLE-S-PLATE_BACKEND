package com.example.ORACLE.S_PLATE_BACKEND.payments.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record RefundDto(
        String id,
        String paymentId,
        String orderId,
        String gatewayRefundId,
        BigDecimal amount,
        String reason,
        String status,
        Instant createdAt
) {
}
