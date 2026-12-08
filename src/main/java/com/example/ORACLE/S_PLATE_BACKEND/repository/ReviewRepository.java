package com.example.ORACLE.S_PLATE_BACKEND.repository;

import com.example.ORACLE.S_PLATE_BACKEND.entity.Review;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends JpaRepository<Review, String> {
    List<Review> findByFoodItemId(String foodItemId);
    List<Review> findByRestaurantIdOrderByCreatedAtDesc(String restaurantId);
    Optional<Review> findByOrderId(String orderId);
    boolean existsByOrderIdAndUserId(String orderId, String userId);
}
