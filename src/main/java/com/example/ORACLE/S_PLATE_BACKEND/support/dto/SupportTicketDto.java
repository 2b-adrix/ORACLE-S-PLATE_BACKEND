package com.example.ORACLE.S_PLATE_BACKEND.support.dto;

import java.time.Instant;

public record SupportTicketDto(
        String id,
        String userId,
        String userName,
        String orderId,
        String category,
        String subject,
        String description,
        String status,
        String assignedAdminId,
        Instant createdAt,
        Instant updatedAt
) {
}
