package com.example.ORACLE.S_PLATE_BACKEND.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

@Component
public class RealtimeWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeWebSocketHandler.class);

    private final ObjectMapper objectMapper;
    private final Map<String, CopyOnWriteArraySet<WebSocketSession>> sessionsByUser = new ConcurrentHashMap<>();
    private final Map<String, CopyOnWriteArraySet<WebSocketSession>> sessionsByRole = new ConcurrentHashMap<>();
    private final Map<String, WebSocketSession> wrappedSessions = new ConcurrentHashMap<>();

    public RealtimeWebSocketHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String userId = (String) session.getAttributes().get(RealtimeWebSocketHandshakeInterceptor.ATTR_USER_ID);
        @SuppressWarnings("unchecked")
        List<String> roles = (List<String>) session.getAttributes()
                .getOrDefault(RealtimeWebSocketHandshakeInterceptor.ATTR_ROLES, List.of());

        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024);
        wrappedSessions.put(session.getId(), safeSession);

        if (userId != null) {
            sessionsByUser.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>()).add(safeSession);
        }
        for (String role : roles) {
            sessionsByRole.computeIfAbsent(role.toUpperCase(Locale.ROOT), k -> new CopyOnWriteArraySet<>()).add(safeSession);
        }

        sendToSession(safeSession, Map.of(
                "eventId", UUID.randomUUID().toString(),
                "eventType", "CONNECTED",
                "aggregateType", "SESSION",
                "aggregateId", userId != null ? userId : "",
                "timestamp", Instant.now().toString(),
                "payload", Map.of("roles", roles)
        ));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String payload = message.getPayload();
        if ("PING".equalsIgnoreCase(payload != null ? payload.trim() : "")) {
            WebSocketSession safe = wrappedSessions.getOrDefault(session.getId(), session);
            sendToSession(safe, Map.of(
                    "eventId", UUID.randomUUID().toString(),
                    "eventType", "PONG",
                    "timestamp", Instant.now().toString()
            ));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        removeSession(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        removeSession(session.getId());
    }

    public void broadcastEvent(String eventId,
                               String eventType,
                               String aggregateType,
                               String aggregateId,
                               Collection<String> targetUserIds,
                               Collection<String> targetRoles,
                               Map<String, Object> payload) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", eventType);
        envelope.put("aggregateType", aggregateType);
        envelope.put("aggregateId", aggregateId);
        envelope.put("timestamp", Instant.now().toString());
        envelope.put("payload", payload != null ? payload : Map.of());

        Set<WebSocketSession> recipients = new LinkedHashSet<>();
        if (targetUserIds != null) {
            for (String uid : targetUserIds) {
                if (uid == null || uid.isBlank()) continue;
                CopyOnWriteArraySet<WebSocketSession> set = sessionsByUser.get(uid);
                if (set != null) recipients.addAll(set);
            }
        }
        if (targetRoles != null) {
            for (String role : targetRoles) {
                if (role == null || role.isBlank()) continue;
                CopyOnWriteArraySet<WebSocketSession> set = sessionsByRole.get(role.toUpperCase(Locale.ROOT));
                if (set != null) recipients.addAll(set);
            }
        }

        for (WebSocketSession target : recipients) {
            sendToSession(target, envelope);
        }
    }

    public int getActiveSessionCount() {
        return wrappedSessions.size();
    }

    private void sendToSession(WebSocketSession session, Map<String, Object> envelope) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(envelope);
            session.sendMessage(new TextMessage(json));
        } catch (Exception ex) {
            log.debug("Failed to send WebSocket message to session {}: {}", session.getId(), ex.getMessage());
        }
    }

    private void removeSession(String sessionId) {
        WebSocketSession removed = wrappedSessions.remove(sessionId);
        if (removed == null) {
            return;
        }
        sessionsByUser.values().forEach(set -> set.remove(removed));
        sessionsByRole.values().forEach(set -> set.remove(removed));
    }
}
