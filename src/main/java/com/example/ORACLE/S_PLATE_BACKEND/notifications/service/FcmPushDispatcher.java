package com.example.ORACLE.S_PLATE_BACKEND.notifications.service;

import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceToken;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Component
public class FcmPushDispatcher {

    private static final Logger log = LoggerFactory.getLogger(FcmPushDispatcher.class);

    private final FcmDeviceTokenRepository tokenRepository;
    private final RestClient restClient = RestClient.create();

    @Value("${app.fcm.legacy-endpoint:}")
    private String fcmEndpoint;

    @Value("${app.fcm.server-key:}")
    private String fcmServerKey;

    public FcmPushDispatcher(FcmDeviceTokenRepository tokenRepository) {
        this.tokenRepository = tokenRepository;
    }

    public boolean isConfigured() {
        return fcmEndpoint != null && !fcmEndpoint.isBlank()
                && fcmServerKey != null && !fcmServerKey.isBlank();
    }

    public void sendToUsersIfConfigured(Collection<String> userIds,
                                        String title,
                                        String body,
                                        Map<String, Object> data) {
        if (!isConfigured() || userIds == null || userIds.isEmpty()) {
            return;
        }
        for (String userId : userIds) {
            List<FcmDeviceToken> tokens = tokenRepository.findByUserId(userId);
            for (FcmDeviceToken deviceToken : tokens) {
                try {
                    Map<String, Object> payload = Map.of(
                            "to", deviceToken.getToken(),
                            "notification", Map.of("title", title, "body", body),
                            "data", data != null ? data : Map.of()
                    );
                    restClient.post()
                            .uri(fcmEndpoint)
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("Authorization", "key=" + fcmServerKey)
                            .body(payload)
                            .retrieve()
                            .toBodilessEntity();
                } catch (Exception ex) {
                    log.warn("FCM push delivery failed for user {}: {}", userId, ex.getMessage());
                }
            }
        }
    }
}
