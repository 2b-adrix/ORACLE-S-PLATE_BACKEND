package com.example.ORACLE.S_PLATE_BACKEND.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    private String name;

    @Column(unique = true)
    private String email;

    @JsonIgnore
    private String password;

    private String role;

    @Column(name = "profile_image")
    private String profileImage;

    private String status;

    @Column(length = 32)
    private String phone;

    @Column(name = "account_status", length = 32)
    private String accountStatus = "ACTIVE";

    @Column(name = "email_verified", nullable = false)
    private Boolean emailVerified = true;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
