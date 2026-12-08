package com.example.ORACLE.S_PLATE_BACKEND.payments;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RefundRepository extends JpaRepository<Refund, String> {
    List<Refund> findByOrderIdOrderByCreatedAtDesc(String orderId);
    List<Refund> findByPaymentIdOrderByCreatedAtDesc(String paymentId);
}
