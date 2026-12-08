package com.example.ORACLE.S_PLATE_BACKEND.finance;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Entity
@Table(name = "financial_ledger")
public class FinancialLedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "payment_id")
    private String paymentId;

    @Column(name = "entry_type", nullable = false, length = 64)
    private String entryType;

    @Column(name = "beneficiary_type", nullable = false, length = 32)
    private String beneficiaryType;

    @Column(name = "beneficiary_id", nullable = false)
    private String beneficiaryId;

    @Column(nullable = false, length = 16)
    private String direction;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "reference_id")
    private String referenceId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
