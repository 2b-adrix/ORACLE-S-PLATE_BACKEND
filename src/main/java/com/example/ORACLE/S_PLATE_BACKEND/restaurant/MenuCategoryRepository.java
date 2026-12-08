package com.example.ORACLE.S_PLATE_BACKEND.restaurant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MenuCategoryRepository extends JpaRepository<MenuCategory, String> {
    List<MenuCategory> findByRestaurantIdOrderByDisplayOrderAscNameAsc(String restaurantId);
    List<MenuCategory> findByRestaurantIdAndIsActiveTrueOrderByDisplayOrderAscNameAsc(String restaurantId);
}
