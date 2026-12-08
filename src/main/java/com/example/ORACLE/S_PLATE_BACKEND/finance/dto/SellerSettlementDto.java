package com.example.ORACLE.S_PLATE_BACKEND.finance.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record SellerSettlementDto(
        String id,
        String restaurantId,
        String restaurantName,
        String sellerUserId,
        Instant periodStart,
        Instant periodEnd,
        BigDecimal grossAmount,
        BigDecimal commissionAmount,
        BigDecimal netAmount,
        String status,
        String gatewayTransferId,
        Instant settledAt,
        Instant createdAt
) {
}
