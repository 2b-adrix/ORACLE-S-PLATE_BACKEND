package com.example.ORACLE.S_PLATE_BACKEND.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.math.BigDecimal;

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

    @Column(name = "restaurant_id")
    private String restaurantId;

    @Column(name = "unit_price_snapshot", precision = 12, scale = 2)
    private BigDecimal unitPriceSnapshot;

    @Column(name = "line_total", precision = 12, scale = 2)
    private BigDecimal lineTotal;
}
