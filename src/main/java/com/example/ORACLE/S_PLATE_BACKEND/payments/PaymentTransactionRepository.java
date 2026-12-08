package com.example.ORACLE.S_PLATE_BACKEND.payments;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, String> {
    boolean existsByGatewayEventId(String gatewayEventId);
    List<PaymentTransaction> findByPaymentIdOrderByCreatedAtDesc(String paymentId);
}
