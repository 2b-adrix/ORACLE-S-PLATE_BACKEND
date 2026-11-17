package com.example.ORACLE.S_PLATE_BACKEND.entity;
import jakarta.persistence.*;
import lombok.Data;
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

    @OneToMany(cascade = CascadeType.ALL)
    @JoinColumn(name = "order_id")
    private List<OrderItem> items;
}