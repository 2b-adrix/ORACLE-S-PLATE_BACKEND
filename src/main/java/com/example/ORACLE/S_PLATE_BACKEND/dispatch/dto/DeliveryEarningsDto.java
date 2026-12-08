package com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto;

import java.math.BigDecimal;

public record DeliveryEarningsDto(
        Integer completedDeliveries,
        BigDecimal grossEarnings,
        BigDecimal codCashCollected,
        BigDecimal pendingPayout
) {
}
