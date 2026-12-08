package com.example.ORACLE.S_PLATE_BACKEND.payments.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PaymentStatusDto(
        String id,
        String orderId,
        String provider,
        String gatewayOrderId,
        String gatewayPaymentId,
        BigDecimal amount,
        String currency,
        String status,
        Instant codCollectedAt,
        Instant createdAt,
        List<RefundDto> refunds
) {
}
