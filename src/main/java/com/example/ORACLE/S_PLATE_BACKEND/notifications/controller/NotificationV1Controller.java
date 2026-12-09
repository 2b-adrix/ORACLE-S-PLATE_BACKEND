package com.example.ORACLE.S_PLATE_BACKEND.notifications.controller;

import com.example.ORACLE.S_PLATE_BACKEND.notifications.dto.NotificationDto;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.dto.NotificationListResponse;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.dto.RegisterFcmTokenRequest;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.FcmPushDispatcher;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.NotificationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationV1Controller {

    private final NotificationService notificationService;
    private final FcmPushDispatcher fcmPushDispatcher;

    public NotificationV1Controller(NotificationService notificationService,
                                  FcmPushDispatcher fcmPushDispatcher) {
        this.notificationService = notificationService;
        this.fcmPushDispatcher = fcmPushDispatcher;
    }

    @PostMapping("/fcm-token")
    public ResponseEntity<Map<String, Object>> registerFcmToken(
            Authentication auth,
            @Valid @RequestBody RegisterFcmTokenRequest request) {
        notificationService.registerFcmToken(auth.getName(), request);
        return ResponseEntity.ok(Map.of(
                "registered", true,
                "pushDeliveryConfigured", fcmPushDispatcher.isConfigured()
        ));
    }

    @DeleteMapping("/fcm-token")
    public ResponseEntity<Map<String, Object>> unregisterFcmToken(
            Authentication auth,
            @RequestParam(required = false) String token) {
        notificationService.unregisterFcmToken(auth.getName(), token);
        return ResponseEntity.ok(Map.of("unregistered", true));
    }

    @GetMapping
    public ResponseEntity<NotificationListResponse> listNotifications(Authentication auth) {
        return ResponseEntity.ok(notificationService.listUserNotifications(auth.getName()));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<NotificationDto> markRead(Authentication auth, @PathVariable String id) {
        return ResponseEntity.ok(notificationService.markAsRead(auth.getName(), id));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<Map<String, Object>> markAllRead(Authentication auth) {
        notificationService.markAllAsRead(auth.getName());
        return ResponseEntity.ok(Map.of("success", true));
    }
}
