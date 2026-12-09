package com.example.ORACLE.S_PLATE_BACKEND.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@Entity
@Table(name = "orders")
public class Order {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    private String userId;
    private String userName;
    private Double totalAmount;
    private String address;
    private String paymentMethod;
    private String status;
    private Long timestamp;
    private String deliveryPersonId;

    @Column(name = "order_number", length = 64)
    private String orderNumber;

    @Column(name = "restaurant_id")
    private String restaurantId;

    @Column(name = "city_id")
    private String cityId;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "delivery_lat")
    private Double deliveryLat;

    @Column(name = "delivery_lng")
    private Double deliveryLng;

    @Column(name = "pickup_lat")
    private Double pickupLat;

    @Column(name = "pickup_lng")
    private Double pickupLng;

    @Column(name = "item_subtotal", precision = 12, scale = 2)
    private BigDecimal itemSubtotal;

    @Column(name = "tax_amount", precision = 12, scale = 2)
    private BigDecimal taxAmount;

    @Column(name = "discount_amount", precision = 12, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "delivery_fee", precision = 12, scale = 2)
    private BigDecimal deliveryFee;

    @Column(name = "payment_status", length = 32)
    private String paymentStatus = "PENDING";

    @Column(name = "cod_collection_status", length = 32)
    private String codCollectionStatus;

    @Column(name = "delivery_otp_hash")
    private String deliveryOtpHash;

    @Column(name = "delivery_otp_created_at")
    private Instant deliveryOtpCreatedAt;

    @Column(name = "delivery_otp_failed_attempts")
    private Integer deliveryOtpFailedAttempts = 0;

    @Column(name = "delivery_otp_last_generated_at")
    private Instant deliveryOtpLastGeneratedAt;

    @Column(name = "delivery_otp_regeneration_count")
    private Integer deliveryOtpRegenerationCount = 0;

    @Column(name = "estimated_prep_minutes")
    private Integer estimatedPrepMinutes;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "placed_at")
    private Instant placedAt = Instant.now();

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "order_id")
    private List<OrderItem> items;
}
