package com.example.ORACLE.S_PLATE_BACKEND.restaurant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RestaurantRepository extends JpaRepository<Restaurant, String> {
    List<Restaurant> findByOwnerUserIdOrderByCreatedAtDesc(String ownerUserId);
    List<Restaurant> findByApprovalStatusAndIsOnlineTrueOrderByNameAsc(String approvalStatus);
    List<Restaurant> findByCityIdAndApprovalStatusAndIsOnlineTrueOrderByNameAsc(String cityId, String approvalStatus);
    List<Restaurant> findByApprovalStatusOrderByCreatedAtDesc(String approvalStatus);
    List<Restaurant> findByCityIdOrderByCreatedAtDesc(String cityId);
}
