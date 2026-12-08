package com.example.ORACLE.S_PLATE_BACKEND.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "admin_profiles")
public class AdminProfile {

    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "admin_level", nullable = false, length = 32)
    private String adminLevel = "OPS_ADMIN";

    @Column(name = "permissions_json", columnDefinition = "TEXT")
    private String permissionsJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
