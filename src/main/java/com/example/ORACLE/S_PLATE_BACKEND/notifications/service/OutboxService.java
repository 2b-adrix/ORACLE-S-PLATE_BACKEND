package com.example.ORACLE.S_PLATE_BACKEND.notifications.service;

import com.example.ORACLE.S_PLATE_BACKEND.notifications.OutboxEvent;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public OutboxService(OutboxEventRepository outboxEventRepository, ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public OutboxEvent publish(String aggregateType,
                               String aggregateId,
                               String eventType,
                               Collection<String> targetUserIds,
                               Collection<String> targetRoles,
                               String notificationTitle,
                               String notificationBody,
                               Map<String, Object> data) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("targetUserIds", targetUserIds == null ? List.of()
                : targetUserIds.stream().filter(s -> s != null && !s.isBlank()).distinct().toList());
        envelope.put("targetRoles", targetRoles == null ? List.of()
                : targetRoles.stream().filter(s -> s != null && !s.isBlank()).distinct().toList());
        if (notificationTitle != null && !notificationTitle.isBlank()) {
            envelope.put("notificationTitle", notificationTitle);
        }
        if (notificationBody != null && !notificationBody.isBlank()) {
            envelope.put("notificationBody", notificationBody);
        }
        envelope.put("data", data != null ? data : Map.of());

        OutboxEvent event = new OutboxEvent();
        event.setAggregateType(aggregateType);
        event.setAggregateId(aggregateId);
        event.setEventType(eventType);
        event.setStatus("PENDING");
        try {
            event.setPayloadJson(objectMapper.writeValueAsString(envelope));
        } catch (Exception ex) {
            event.setPayloadJson("{}");
        }
        return outboxEventRepository.save(event);
    }
}
