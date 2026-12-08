package com.example.ORACLE.S_PLATE_BACKEND.payments;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Entity
@Table(name = "refunds")
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "payment_id", nullable = false)
    private String paymentId;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "gateway_refund_id", length = 128)
    private String gatewayRefundId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(length = 500)
    private String reason;

    @Column(nullable = false, length = 32)
    private String status = "INITIATED";

    @Column(name = "initiated_by_user_id")
    private String initiatedByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
