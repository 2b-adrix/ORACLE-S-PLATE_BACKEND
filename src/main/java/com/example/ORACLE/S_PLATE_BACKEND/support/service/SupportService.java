package com.example.ORACLE.S_PLATE_BACKEND.support.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.OutboxService;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import com.example.ORACLE.S_PLATE_BACKEND.support.SupportTicket;
import com.example.ORACLE.S_PLATE_BACKEND.support.SupportTicketRepository;
import com.example.ORACLE.S_PLATE_BACKEND.support.dto.CreateSupportTicketRequest;
import com.example.ORACLE.S_PLATE_BACKEND.support.dto.SupportTicketDto;
import com.example.ORACLE.S_PLATE_BACKEND.support.dto.UpdateSupportTicketStatusRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class SupportService {

    private static final Set<String> VALID_STATUSES = Set.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED");

    private final SupportTicketRepository supportTicketRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final OutboxService outboxService;
    private final AuditService auditService;

    public SupportService(SupportTicketRepository supportTicketRepository,
                          UserRepository userRepository,
                          OrderRepository orderRepository,
                          RestaurantRepository restaurantRepository,
                          OutboxService outboxService,
                          AuditService auditService) {
        this.supportTicketRepository = supportTicketRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.outboxService = outboxService;
        this.auditService = auditService;
    }

    @Transactional
    public SupportTicketDto createTicket(String userId, CreateSupportTicketRequest request) {
        String orderId = request.orderId() != null && !request.orderId().isBlank() ? request.orderId().trim() : null;
        if (orderId != null) {
            Order order = orderRepository.findById(orderId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Referenced order not found"));
            boolean isSellerOwner = order.getRestaurantId() != null && restaurantRepository.findById(order.getRestaurantId())
                    .map(r -> userId.equals(r.getOwnerUserId()))
                    .orElse(false);
            boolean participates = userId.equals(order.getUserId())
                    || isSellerOwner
                    || userId.equals(order.getDeliveryPersonId());
            if (!participates) {
                throw new ApiException(HttpStatus.FORBIDDEN, "ORDER_ACCESS_DENIED", "You cannot link an order you are not part of");
            }
        }

        SupportTicket ticket = new SupportTicket();
        ticket.setUserId(userId);
        ticket.setOrderId(orderId);
        ticket.setCategory(request.category().trim().toUpperCase(Locale.ROOT));
        ticket.setSubject(request.subject().trim());
        ticket.setDescription(request.description().trim());
        ticket.setStatus("OPEN");
        Instant now = Instant.now();
        ticket.setCreatedAt(now);
        ticket.setUpdatedAt(now);

        SupportTicket saved = supportTicketRepository.save(ticket);
        outboxService.publish(
                "SUPPORT_TICKET",
                saved.getId(),
                "SUPPORT_TICKET_CREATED",
                List.of(),
                List.of("ADMIN"),
                "New Support Ticket",
                saved.getSubject(),
                Map.of("ticketId", saved.getId(), "category", saved.getCategory())
        );
        auditService.record(userId, "USER", "SUPPORT_TICKET_CREATED", "SUPPORT_TICKET", saved.getId(), null, null);
        return toDto(saved);
    }

    public List<SupportTicketDto> listMyTickets(String userId) {
        return supportTicketRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toDto)
                .toList();
    }

    public List<SupportTicketDto> adminListTickets(String status) {
        List<SupportTicket> rows = (status == null || status.isBlank())
                ? supportTicketRepository.findAllByOrderByCreatedAtDesc()
                : supportTicketRepository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase(Locale.ROOT));
        return rows.stream().map(this::toDto).toList();
    }

    @Transactional
    public SupportTicketDto adminUpdateStatus(String adminId, String ticketId, UpdateSupportTicketStatusRequest request) {
        String normalized = request.status().trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TICKET_STATUS",
                    "Status must be one of: " + String.join(", ", VALID_STATUSES));
        }
        SupportTicket ticket = supportTicketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND", "Support ticket not found"));
        ticket.setStatus(normalized);
        String assignee = request.assignedAdminId() != null && !request.assignedAdminId().isBlank()
                ? request.assignedAdminId().trim()
                : adminId;
        ticket.setAssignedAdminId(assignee);
        ticket.setUpdatedAt(Instant.now());

        SupportTicket saved = supportTicketRepository.save(ticket);
        outboxService.publish(
                "SUPPORT_TICKET",
                saved.getId(),
                "SUPPORT_TICKET_UPDATED",
                List.of(saved.getUserId()),
                List.of(),
                "Support Ticket Updated",
                "Your ticket \"" + saved.getSubject() + "\" is now " + normalized,
                Map.of("ticketId", saved.getId(), "status", normalized)
        );
        auditService.record(adminId, "ADMIN", "SUPPORT_TICKET_UPDATED", "SUPPORT_TICKET", saved.getId(),
                "{\"status\":\"" + normalized + "\"}", null);
        return toDto(saved);
    }

    private SupportTicketDto toDto(SupportTicket ticket) {
        String userName = userRepository.findById(ticket.getUserId())
                .map(User::getName)
                .orElse("Platform User");
        return new SupportTicketDto(
                ticket.getId(),
                ticket.getUserId(),
                userName,
                ticket.getOrderId(),
                ticket.getCategory(),
                ticket.getSubject(),
                ticket.getDescription(),
                ticket.getStatus(),
                ticket.getAssignedAdminId(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt()
        );
    }
}
