package com.example.ORACLE.S_PLATE_BACKEND.notifications.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.*;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.dto.NotificationDto;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.dto.NotificationListResponse;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.dto.RegisterFcmTokenRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final FcmDeviceTokenRepository fcmDeviceTokenRepository;

    public NotificationService(NotificationRepository notificationRepository,
                               FcmDeviceTokenRepository fcmDeviceTokenRepository) {
        this.notificationRepository = notificationRepository;
        this.fcmDeviceTokenRepository = fcmDeviceTokenRepository;
    }

    @Transactional
    public void registerFcmToken(String userId, RegisterFcmTokenRequest request) {
        String cleanToken = request.token().trim();
        String flavor = request.appFlavor() != null && !request.appFlavor().isBlank()
                ? request.appFlavor().trim().toUpperCase(Locale.ROOT)
                : "BUYER";

        FcmDeviceToken existing = fcmDeviceTokenRepository.findByToken(cleanToken).orElse(null);
        if (existing != null) {
            existing.setUserId(userId);
            existing.setAppFlavor(flavor);
            existing.setUpdatedAt(Instant.now());
            fcmDeviceTokenRepository.save(existing);
        } else {
            FcmDeviceToken created = new FcmDeviceToken();
            created.setUserId(userId);
            created.setAppFlavor(flavor);
            created.setToken(cleanToken);
            created.setUpdatedAt(Instant.now());
            fcmDeviceTokenRepository.save(created);
        }
    }

    @Transactional
    public void unregisterFcmToken(String userId, String token) {
        if (token != null && !token.isBlank()) {
            fcmDeviceTokenRepository.deleteByUserIdAndToken(userId, token.trim());
        } else {
            fcmDeviceTokenRepository.deleteByUserId(userId);
        }
    }

    public NotificationListResponse listUserNotifications(String userId) {
        List<NotificationDto> list = notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toDto)
                .toList();
        long unread = notificationRepository.countByUserIdAndIsReadFalse(userId);
        return new NotificationListResponse(list, unread);
    }

    @Transactional
    public NotificationDto markAsRead(String userId, String notificationId) {
        NotificationEntity entity = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "Notification not found"));
        entity.setIsRead(true);
        return toDto(notificationRepository.save(entity));
    }

    @Transactional
    public void markAllAsRead(String userId) {
        List<NotificationEntity> unread = notificationRepository.findByUserIdAndIsReadFalse(userId);
        for (NotificationEntity entity : unread) {
            entity.setIsRead(true);
        }
        notificationRepository.saveAll(unread);
    }

    private NotificationDto toDto(NotificationEntity e) {
        return new NotificationDto(
                e.getId(),
                e.getEventType(),
                e.getTitle(),
                e.getBody(),
                e.getDataJson(),
                Boolean.TRUE.equals(e.getIsRead()),
                e.getCreatedAt()
        );
    }
}
