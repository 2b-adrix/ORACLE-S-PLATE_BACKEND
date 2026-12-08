package com.example.ORACLE.S_PLATE_BACKEND.repository;

import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FoodItemRepository extends JpaRepository<FoodItem, String> {
    List<FoodItem> findBySellerId(String sellerId);
    List<FoodItem> findByRestaurantId(String restaurantId);
    List<FoodItem> findByRestaurantIdAndIsAvailableTrue(String restaurantId);
    List<FoodItem> findByNameContainingIgnoreCase(String query);
}
