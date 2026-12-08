package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

import java.time.Instant;

public record OrderStatusHistoryDto(
        String id,
        String fromStatus,
        String toStatus,
        String actorUserId,
        String actorRole,
        String note,
        Instant createdAt
) {
}
