package com.example.ORACLE.S_PLATE_BACKEND.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "reviews")
public class Review {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    private String foodItemId;
    @Column(name = "restaurant_id")
    private String restaurantId;
    @Column(name = "order_id")
    private String orderId;
    private String userId;
    private String userName;
    private Float rating;
    private String comment;
    private Long timestamp;
    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
