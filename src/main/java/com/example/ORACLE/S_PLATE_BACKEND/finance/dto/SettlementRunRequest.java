package com.example.ORACLE.S_PLATE_BACKEND.finance.dto;

import java.time.Instant;

public record SettlementRunRequest(
        Instant periodStart,
        Instant periodEnd
) {
}
