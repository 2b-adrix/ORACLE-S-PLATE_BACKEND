package com.example.ORACLE.S_PLATE_BACKEND.notifications;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FcmDeviceTokenRepository extends JpaRepository<FcmDeviceToken, String> {
    Optional<FcmDeviceToken> findByToken(String token);
    List<FcmDeviceToken> findByUserId(String userId);
    void deleteByUserIdAndToken(String userId, String token);
    void deleteByUserId(String userId);
    void deleteByToken(String token);
}
