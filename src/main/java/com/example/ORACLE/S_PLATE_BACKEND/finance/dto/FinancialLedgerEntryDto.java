package com.example.ORACLE.S_PLATE_BACKEND.finance.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record FinancialLedgerEntryDto(
        String id,
        String orderId,
        String paymentId,
        String entryType,
        String beneficiaryType,
        String beneficiaryId,
        String direction,
        BigDecimal amount,
        String referenceId,
        Instant createdAt
) {
}
