package com.example.ORACLE.S_PLATE_BACKEND.identity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeliveryProfileRepository extends JpaRepository<DeliveryProfile, String> {
    List<DeliveryProfile> findByCityIdAndIsOnlineTrueAndKycStatus(String cityId, String kycStatus);
}
