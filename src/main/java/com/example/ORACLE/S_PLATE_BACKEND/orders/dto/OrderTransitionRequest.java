package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

public record OrderTransitionRequest(
        Integer estimatedPrepMinutes,
        String reason
) {
}
