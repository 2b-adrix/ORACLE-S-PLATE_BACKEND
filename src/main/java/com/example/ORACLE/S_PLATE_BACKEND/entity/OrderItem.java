package com.example.ORACLE.S_PLATE_BACKEND.entity;

import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
@Table(name = "order_items")
public class OrderItem {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    private String foodItemId;
    private String name;
    private Integer quantity;
    private Double price;
    private String imageUrl;
    private String sellerId;
}
