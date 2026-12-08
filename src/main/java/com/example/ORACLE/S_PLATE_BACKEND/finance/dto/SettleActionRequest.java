package com.example.ORACLE.S_PLATE_BACKEND.finance.dto;

public record SettleActionRequest(
        String gatewayReferenceId,
        String note
) {
}
