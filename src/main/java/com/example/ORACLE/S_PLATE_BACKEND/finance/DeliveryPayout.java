package com.example.ORACLE.S_PLATE_BACKEND.finance;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Entity
@Table(name = "delivery_payouts")
public class DeliveryPayout {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "delivery_user_id", nullable = false)
    private String deliveryUserId;

    @Column(name = "period_start", nullable = false)
    private Instant periodStart;

    @Column(name = "period_end", nullable = false)
    private Instant periodEnd;

    @Column(name = "gross_earnings", nullable = false, precision = 12, scale = 2)
    private BigDecimal grossEarnings;

    @Column(name = "cod_deductions", nullable = false, precision = 12, scale = 2)
    private BigDecimal codDeductions = BigDecimal.ZERO;

    @Column(name = "net_payout", nullable = false, precision = 12, scale = 2)
    private BigDecimal netPayout;

    @Column(nullable = false, length = 32)
    private String status = "PENDING";

    @Column(name = "gateway_payout_id", length = 128)
    private String gatewayPayoutId;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
