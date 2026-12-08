package com.example.ORACLE.S_PLATE_BACKEND.buyer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BuyerAddressRepository extends JpaRepository<BuyerAddress, String> {
    List<BuyerAddress> findByUserIdOrderByIsDefaultDescCreatedAtDesc(String userId);
}
