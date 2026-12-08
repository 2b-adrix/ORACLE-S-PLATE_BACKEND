package com.example.ORACLE.S_PLATE_BACKEND.restaurant;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Entity
@Table(name = "restaurants")
public class Restaurant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "owner_user_id", nullable = false)
    private String ownerUserId;

    @Column(name = "city_id", nullable = false)
    private String cityId;

    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false, length = 500)
    private String address;

    @Column(nullable = false)
    private Double lat;

    @Column(nullable = false)
    private Double lng;

    @Column(length = 32)
    private String phone;

    @Column(name = "opening_time", nullable = false, length = 16)
    private String openingTime = "09:00";

    @Column(name = "closing_time", nullable = false, length = 16)
    private String closingTime = "23:00";

    @Column(name = "approval_status", nullable = false, length = 32)
    private String approvalStatus = "PENDING";

    @Column(name = "is_online", nullable = false)
    private Boolean isOnline = false;

    @Column(name = "commission_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal commissionRate = new BigDecimal("15.00");

    @Column(name = "document_url", length = 500)
    private String documentUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
