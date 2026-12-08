package com.example.ORACLE.S_PLATE_BACKEND.finance.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record DeliveryPayoutDto(
        String id,
        String deliveryUserId,
        String partnerName,
        Instant periodStart,
        Instant periodEnd,
        BigDecimal grossEarnings,
        BigDecimal codDeductions,
        BigDecimal netPayout,
        String status,
        String gatewayPayoutId,
        Instant paidAt,
        Instant createdAt
) {
}
