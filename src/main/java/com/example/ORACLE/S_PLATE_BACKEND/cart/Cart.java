package com.example.ORACLE.S_PLATE_BACKEND.cart;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "carts")
public class Cart {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "user_id", nullable = false, unique = true)
    private String userId;

    @Column(name = "restaurant_id")
    private String restaurantId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
