package com.example.ORACLE.S_PLATE_BACKEND.dispatch;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Entity
@Table(name = "delivery_assignments")
public class DeliveryAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "delivery_partner_id", nullable = false)
    private String deliveryPartnerId;

    @Column(name = "attempt_number", nullable = false)
    private Integer attemptNumber = 1;

    @Column(name = "distance_km", precision = 6, scale = 2)
    private BigDecimal distanceKm;

    @Column(name = "search_radius_km")
    private Integer searchRadiusKm;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "offered_at", nullable = false)
    private Instant offeredAt = Instant.now();

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "assigned_by_admin_id")
    private String assignedByAdminId;

    @Version
    @Column(nullable = false)
    private Long version = 0L;
}
