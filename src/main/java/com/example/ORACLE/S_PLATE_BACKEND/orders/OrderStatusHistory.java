package com.example.ORACLE.S_PLATE_BACKEND.orders;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "order_status_history")
public class OrderStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "from_status", length = 64)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 64)
    private String toStatus;

    @Column(name = "actor_user_id")
    private String actorUserId;

    @Column(name = "actor_role", length = 32)
    private String actorRole;

    @Column(length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
