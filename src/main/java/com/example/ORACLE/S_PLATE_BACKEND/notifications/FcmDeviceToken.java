package com.example.ORACLE.S_PLATE_BACKEND.notifications;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

@Data
@Entity
@Table(name = "fcm_device_tokens")
public class FcmDeviceToken {

    @Id
    private String id = UUID.randomUUID().toString();

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "app_flavor", nullable = false, length = 32)
    private String appFlavor;

    @Column(nullable = false, unique = true, length = 512)
    private String token;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
