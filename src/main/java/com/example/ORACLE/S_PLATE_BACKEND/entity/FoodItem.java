package com.example.ORACLE.S_PLATE_BACKEND.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "food_items")
public class FoodItem {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    private String name;
    private String description;
    private Double price;
    private String imageUrl;
    private String sellerId;
    private String category;
    private Float rating;
    private Integer reviewCount;

    @Column(name = "restaurant_id")
    private String restaurantId;

    @Column(name = "category_id")
    private String categoryId;

    @Column(name = "is_veg", nullable = false)
    private Boolean isVeg = true;

    @Column(name = "is_available", nullable = false)
    private Boolean isAvailable = true;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
