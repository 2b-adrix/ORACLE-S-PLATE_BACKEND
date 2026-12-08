package com.example.ORACLE.S_PLATE_BACKEND.notifications;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<NotificationEntity, String> {
    List<NotificationEntity> findTop50ByUserIdOrderByCreatedAtDesc(String userId);
    long countByUserIdAndIsReadFalse(String userId);
    Optional<NotificationEntity> findByIdAndUserId(String id, String userId);
    List<NotificationEntity> findByUserIdAndIsReadFalse(String userId);
}
