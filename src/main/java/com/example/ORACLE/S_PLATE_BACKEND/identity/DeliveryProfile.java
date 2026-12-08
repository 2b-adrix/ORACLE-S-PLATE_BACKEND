package com.example.ORACLE.S_PLATE_BACKEND.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "delivery_profiles")
public class DeliveryProfile {

    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "partner_code", unique = true, length = 64)
    private String partnerCode;

    @Column(name = "city_id")
    private String cityId;

    @Column(name = "vehicle_type", length = 64)
    private String vehicleType;

    @Column(name = "vehicle_number", length = 64)
    private String vehicleNumber;

    @Column(name = "license_number", length = 64)
    private String licenseNumber;

    @Column(name = "kyc_status", nullable = false, length = 32)
    private String kycStatus = "PENDING";

    @Column(name = "is_online", nullable = false)
    private Boolean isOnline = false;

    @Column(name = "current_lat")
    private Double currentLat;

    @Column(name = "current_lng")
    private Double currentLng;

    @Column(name = "last_location_at")
    private Instant lastLocationAt;

    @Column(name = "razorpayx_fund_account_id", length = 128)
    private String razorpayxFundAccountId;

    @Column(nullable = false)
    private Float rating = 5.0f;

    @Column(name = "total_deliveries", nullable = false)
    private Integer totalDeliveries = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
