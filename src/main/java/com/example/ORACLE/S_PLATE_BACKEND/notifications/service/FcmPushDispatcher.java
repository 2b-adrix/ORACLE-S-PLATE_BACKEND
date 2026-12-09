package com.example.ORACLE.S_PLATE_BACKEND.notifications.service;

import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceToken;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceTokenRepository;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.AndroidNotification;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public class FcmPushDispatcher {

    private static final Logger log = LoggerFactory.getLogger(FcmPushDispatcher.class);
    private static final String FIREBASE_APP_NAME = "oracles-plate-fcm";
    private static final int MAX_ATTEMPTS = 3;

    public interface FcmMessageSender {
        String send(Message message) throws FirebaseMessagingException;
    }

    private final FcmDeviceTokenRepository tokenRepository;
    private final Object initLock = new Object();

    @Value("${app.fcm.enabled:true}")
    private boolean fcmEnabled = true;

    @Value("${app.fcm.project-id:}")
    private String projectId = "";

    @Value("${app.fcm.service-account-path:}")
    private String serviceAccountPath = "";

    @Value("${app.fcm.service-account-json:}")
    private String serviceAccountJson = "";

    private volatile FcmMessageSender messageSenderOverride;
    private volatile FirebaseMessaging firebaseMessaging;

    @Autowired
    public FcmPushDispatcher(FcmDeviceTokenRepository tokenRepository) {
        this.tokenRepository = tokenRepository;
    }

    public FcmPushDispatcher(FcmDeviceTokenRepository tokenRepository, FcmMessageSender messageSenderOverride) {
        this.tokenRepository = tokenRepository;
        this.messageSenderOverride = messageSenderOverride;
        this.fcmEnabled = true;
    }

    @PostConstruct
    public void initIfConfigured() {
        if (!fcmEnabled || messageSenderOverride != null) {
            return;
        }
        try {
            ensureFirebaseMessaging();
        } catch (Exception ex) {
            log.warn("FCM HTTP v1 initialization skipped/failed: {}", ex.getMessage());
        }
    }

    public boolean isConfigured() {
        if (!fcmEnabled) {
            return false;
        }
        if (messageSenderOverride != null) {
            return true;
        }
        return (serviceAccountJson != null && !serviceAccountJson.isBlank())
                || (serviceAccountPath != null && !serviceAccountPath.isBlank());
    }

    public void sendToUsersIfConfigured(Collection<String> userIds,
                                        String title,
                                        String body,
                                        Map<String, Object> data) {
        if (!isConfigured() || userIds == null || userIds.isEmpty()) {
            return;
        }

        FcmMessageSender sender = resolveSender();
        if (sender == null) {
            return;
        }

        Map<String, String> stringData = toStringDataMap(title, body, data);
        String channelId = resolveChannelId(stringData);

        for (String userId : userIds) {
            if (userId == null || userId.isBlank()) {
                continue;
            }
            List<FcmDeviceToken> tokens = tokenRepository.findByUserId(userId);
            for (FcmDeviceToken deviceToken : tokens) {
                dispatchWithRetry(sender, userId, deviceToken, title, body, channelId, stringData);
            }
        }
    }

    private void dispatchWithRetry(FcmMessageSender sender,
                                   String userId,
                                   FcmDeviceToken deviceToken,
                                   String title,
                                   String body,
                                   String channelId,
                                   Map<String, String> stringData) {
        String token = deviceToken.getToken();
        if (token == null || token.isBlank()) {
            return;
        }
        Message message = Message.builder()
                .setToken(token)
                .setNotification(Notification.builder()
                        .setTitle(title)
                        .setBody(body)
                        .build())
                .putAllData(stringData)
                .setAndroidConfig(AndroidConfig.builder()
                        .setPriority(AndroidConfig.Priority.HIGH)
                        .setNotification(AndroidNotification.builder()
                                .setChannelId(channelId)
                                .build())
                        .build())
                .build();

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                sender.send(message);
                return;
            } catch (FirebaseMessagingException ex) {
                MessagingErrorCode code = ex.getMessagingErrorCode();
                if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT) {
                    log.info("Removing invalid/unregistered FCM token ({}) for user {}", maskToken(token), userId);
                    try {
                        tokenRepository.delete(deviceToken);
                    } catch (Exception deleteEx) {
                        log.warn("Failed deleting invalid FCM token for user {}: {}", userId, deleteEx.getMessage());
                    }
                    return;
                }
                boolean transientError = code == MessagingErrorCode.UNAVAILABLE
                        || code == MessagingErrorCode.INTERNAL
                        || code == MessagingErrorCode.QUOTA_EXCEEDED;
                if (!transientError || attempt >= MAX_ATTEMPTS) {
                    log.warn("FCM HTTP v1 delivery failed for user {} (code={}, attempt={}): {}",
                            userId, code, attempt, ex.getMessage());
                    return;
                }
                sleepQuietly(50L * attempt);
            } catch (Exception ex) {
                log.warn("Unexpected FCM HTTP v1 error for user {}: {}", userId, ex.getMessage());
                return;
            }
        }
    }

    private FcmMessageSender resolveSender() {
        if (messageSenderOverride != null) {
            return messageSenderOverride;
        }
        try {
            FirebaseMessaging messaging = ensureFirebaseMessaging();
            return messaging != null ? messaging::send : null;
        } catch (Exception ex) {
            log.warn("Unable to resolve FirebaseMessaging client: {}", ex.getMessage());
            return null;
        }
    }

    private FirebaseMessaging ensureFirebaseMessaging() throws IOException {
        if (firebaseMessaging != null) {
            return firebaseMessaging;
        }
        synchronized (initLock) {
            if (firebaseMessaging != null) {
                return firebaseMessaging;
            }
            if (!isConfigured()) {
                return null;
            }
            FirebaseApp existing = findNamedApp();
            if (existing != null) {
                firebaseMessaging = FirebaseMessaging.getInstance(existing);
                return firebaseMessaging;
            }
            try (InputStream stream = openCredentialsStream()) {
                if (stream == null) {
                    return null;
                }
                GoogleCredentials credentials = GoogleCredentials.fromStream(stream);
                FirebaseOptions.Builder optionsBuilder = FirebaseOptions.builder()
                        .setCredentials(credentials);
                if (projectId != null && !projectId.isBlank()) {
                    optionsBuilder.setProjectId(projectId.trim());
                }
                FirebaseApp app = FirebaseApp.initializeApp(optionsBuilder.build(), FIREBASE_APP_NAME);
                firebaseMessaging = FirebaseMessaging.getInstance(app);
                log.info("Firebase Admin SDK initialized for FCM HTTP v1 (project={})",
                        projectId != null && !projectId.isBlank() ? projectId.trim() : "from-service-account");
                return firebaseMessaging;
            }
        }
    }

    private FirebaseApp findNamedApp() {
        for (FirebaseApp app : FirebaseApp.getApps()) {
            if (FIREBASE_APP_NAME.equals(app.getName())) {
                return app;
            }
        }
        return null;
    }

    private InputStream openCredentialsStream() throws IOException {
        if (serviceAccountJson != null && !serviceAccountJson.isBlank()) {
            return new ByteArrayInputStream(serviceAccountJson.trim().getBytes(StandardCharsets.UTF_8));
        }
        if (serviceAccountPath != null && !serviceAccountPath.isBlank()) {
            return new FileInputStream(serviceAccountPath.trim());
        }
        return null;
    }

    private static Map<String, String> toStringDataMap(String title, String body, Map<String, Object> data) {
        Map<String, String> out = new LinkedHashMap<>();
        if (title != null && !title.isBlank()) {
            out.put("title", title);
        }
        if (body != null && !body.isBlank()) {
            out.put("body", body);
        }
        if (data != null) {
            for (Map.Entry<String, Object> entry : data.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    out.put(entry.getKey(), Objects.toString(entry.getValue()));
                }
            }
        }
        return out;
    }

    private static String resolveChannelId(Map<String, String> stringData) {
        String eventType = stringData.getOrDefault("eventType", stringData.getOrDefault("type", ""));
        if (eventType.contains("OFFER") || eventType.contains("DELIVERY_")) {
            return "delivery_offers";
        }
        return "orders_updates";
    }

    private static String maskToken(String token) {
        if (token == null || token.length() <= 8) {
            return "***";
        }
        return token.substring(0, 4) + "..." + token.substring(token.length() - 4);
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
