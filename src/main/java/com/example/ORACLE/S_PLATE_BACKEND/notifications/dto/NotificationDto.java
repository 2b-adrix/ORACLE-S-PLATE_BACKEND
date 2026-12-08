package com.example.ORACLE.S_PLATE_BACKEND.notifications.dto;

import java.time.Instant;

public record NotificationDto(
        String id,
        String eventType,
        String title,
        String body,
        String dataJson,
        boolean isRead,
        Instant createdAt
) {}
