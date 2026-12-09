package com.example.ORACLE.S_PLATE_BACKEND.notifications.service;

import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.NotificationEntity;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.NotificationRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.OutboxEvent;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.OutboxEventRepository;
import com.example.ORACLE.S_PLATE_BACKEND.realtime.RealtimeWebSocketHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.*;

@Component
public class OutboxProcessor {

    private static final Logger log = LoggerFactory.getLogger(OutboxProcessor.class);
    private static final int MAX_RETRIES = 5;

    private final OutboxEventRepository outboxEventRepository;
    private final NotificationRepository notificationRepository;
    private final UserRoleRepository userRoleRepository;
    private final RealtimeWebSocketHandler webSocketHandler;
    private final FcmPushDispatcher fcmPushDispatcher;
    private final ObjectMapper objectMapper;

    public OutboxProcessor(OutboxEventRepository outboxEventRepository,
                           NotificationRepository notificationRepository,
                           UserRoleRepository userRoleRepository,
                           RealtimeWebSocketHandler webSocketHandler,
                           FcmPushDispatcher fcmPushDispatcher,
                           ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.notificationRepository = notificationRepository;
        this.userRoleRepository = userRoleRepository;
        this.webSocketHandler = webSocketHandler;
        this.fcmPushDispatcher = fcmPushDispatcher;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-ms:1500}")
    @Transactional
    public int processPendingBatch() {
        List<OutboxEvent> pending = outboxEventRepository.findTop50ByStatusOrderByCreatedAtAsc("PENDING");
        if (pending.isEmpty()) {
            return 0;
        }
        int processed = 0;
        for (OutboxEvent event : pending) {
            try {
                dispatchSingleEvent(event);
                event.setStatus("PUBLISHED");
                event.setPublishedAt(Instant.now());
                outboxEventRepository.save(event);
                processed++;
            } catch (Exception ex) {
                int nextRetry = (event.getRetryCount() != null ? event.getRetryCount() : 0) + 1;
                event.setRetryCount(nextRetry);
                if (nextRetry >= MAX_RETRIES) {
                    event.setStatus("FAILED");
                }
                outboxEventRepository.save(event);
                log.warn("Failed processing outbox event {} (attempt {}): {}", event.getId(), nextRetry, ex.getMessage());
            }
        }
        return processed;
    }

    private void dispatchSingleEvent(OutboxEvent event) throws Exception {
        JsonNode root = objectMapper.readTree(event.getPayloadJson() != null ? event.getPayloadJson() : "{}");

        List<String> targetUserIds = new ArrayList<>();
        if (root.has("targetUserIds") && root.get("targetUserIds").isArray()) {
            for (JsonNode n : root.get("targetUserIds")) {
                String uid = n.asText();
                if (uid != null && !uid.isBlank()) targetUserIds.add(uid);
            }
        }

        List<String> targetRoles = new ArrayList<>();
        if (root.has("targetRoles") && root.get("targetRoles").isArray()) {
            for (JsonNode n : root.get("targetRoles")) {
                String role = n.asText();
                if (role != null && !role.isBlank()) targetRoles.add(role);
            }
        }

        Map<String, Object> dataMap = new LinkedHashMap<>();
        if (root.has("data") && root.get("data").isObject()) {
            dataMap = objectMapper.convertValue(root.get("data"), new TypeReference<Map<String, Object>>() {});
        }
        String dataJson = objectMapper.writeValueAsString(dataMap);

        String title = root.hasNonNull("notificationTitle") ? root.get("notificationTitle").asText() : null;
        String body = root.hasNonNull("notificationBody") ? root.get("notificationBody").asText() : null;

        Set<String> persistedRecipients = new LinkedHashSet<>(targetUserIds);
        for (String role : targetRoles) {
            userRoleRepository.findByRoleAndApprovalStatus(
                            role.toUpperCase(Locale.ROOT),
                            RoleApprovalStatus.APPROVED.name()
                    ).stream()
                    .map(UserRole::getUserId)
                    .filter(uid -> uid != null && !uid.isBlank())
                    .forEach(persistedRecipients::add);
        }

        if (title != null && !title.isBlank() && body != null && !body.isBlank() && !persistedRecipients.isEmpty()) {
            List<NotificationEntity> entities = new ArrayList<>();
            for (String uid : persistedRecipients) {
                NotificationEntity n = new NotificationEntity();
                n.setUserId(uid);
                n.setEventType(event.getEventType());
                n.setTitle(title);
                n.setBody(body);
                n.setDataJson(dataJson);
                n.setIsRead(false);
                entities.add(n);
            }
            notificationRepository.saveAll(entities);
            fcmPushDispatcher.sendToUsersIfConfigured(persistedRecipients, title, body, dataMap);
        }

        Map<String, Object> wsPayload = new LinkedHashMap<>(dataMap);
        if (title != null) wsPayload.put("title", title);
        if (body != null) wsPayload.put("body", body);

        webSocketHandler.broadcastEvent(
                event.getId(),
                event.getEventType(),
                event.getAggregateType(),
                event.getAggregateId(),
                targetUserIds,
                targetRoles,
                wsPayload
        );
    }
}
