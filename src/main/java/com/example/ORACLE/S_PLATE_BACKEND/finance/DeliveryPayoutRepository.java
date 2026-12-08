package com.example.ORACLE.S_PLATE_BACKEND.finance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeliveryPayoutRepository extends JpaRepository<DeliveryPayout, String> {
    List<DeliveryPayout> findAllByOrderByCreatedAtDesc();
    List<DeliveryPayout> findByDeliveryUserIdOrderByCreatedAtDesc(String deliveryUserId);
}
