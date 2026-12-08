package com.example.ORACLE.S_PLATE_BACKEND.buyer;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "buyer_addresses")
public class BuyerAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "city_id")
    private String cityId;

    @Column(nullable = false, length = 64)
    private String label;

    @Column(name = "address_line", nullable = false, length = 500)
    private String addressLine;

    @Column(length = 255)
    private String landmark;

    private Double lat;
    private Double lng;

    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
