package com.example.ORACLE.S_PLATE_BACKEND.finance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SellerSettlementRepository extends JpaRepository<SellerSettlement, String> {
    List<SellerSettlement> findAllByOrderByCreatedAtDesc();
    List<SellerSettlement> findBySellerUserIdOrderByCreatedAtDesc(String sellerUserId);
    List<SellerSettlement> findByRestaurantIdOrderByCreatedAtDesc(String restaurantId);
}
