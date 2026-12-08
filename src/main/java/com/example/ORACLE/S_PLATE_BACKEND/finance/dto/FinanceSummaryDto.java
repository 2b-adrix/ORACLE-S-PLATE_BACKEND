package com.example.ORACLE.S_PLATE_BACKEND.finance.dto;

import java.math.BigDecimal;

public record FinanceSummaryDto(
        BigDecimal grossRevenue,
        BigDecimal platformCommission,
        BigDecimal sellerNetEarned,
        BigDecimal sellerSettled,
        BigDecimal sellerPendingSettlement,
        BigDecimal deliveryGrossEarned,
        BigDecimal codCollected,
        BigDecimal deliveryPaidOut,
        BigDecimal deliveryPendingPayout,
        BigDecimal totalRefunds,
        long deliveredOrdersCount,
        boolean razorpayConfigured,
        boolean routeEnabled,
        boolean razorpayXEnabled
) {
}
