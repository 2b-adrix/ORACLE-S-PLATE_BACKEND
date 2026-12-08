package com.example.ORACLE.S_PLATE_BACKEND.notifications.dto;

import java.util.List;

public record NotificationListResponse(
        List<NotificationDto> notifications,
        long unreadCount
) {}
