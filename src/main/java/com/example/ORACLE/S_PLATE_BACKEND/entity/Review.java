package com.example.ORACLE.S_PLATE_BACKEND.entity;

import jakarta.persistence.*;
import lombok.Data;

@Data
@Entity
@Table(name = "reviews")
public class Review {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    private String foodItemId;
    private String userId;
    private String userName;
    private Float rating;
    private String comment;
    private Long timestamp;
}
