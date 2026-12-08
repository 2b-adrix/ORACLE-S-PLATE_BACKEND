package com.example.ORACLE.S_PLATE_BACKEND.entity;

import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
@Table(name = "cart_items")
public class CartItem {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    private String userId;
    private String foodItemId;
    private String name;
    private Double price;
    private String imageUrl;
    private Integer quantity;
    private String sellerId;

    @Column(name = "cart_id")
    private String cartId;

    @Column(name = "restaurant_id")
    private String restaurantId;
}
