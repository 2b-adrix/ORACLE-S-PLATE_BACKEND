package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Review;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.ReviewRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private FoodItemRepository foodItemRepository;

    @GetMapping("/{foodItemId}")
    public List<Review> getReviews(@PathVariable String foodItemId) {
        return reviewRepository.findByFoodItemId(foodItemId);
    }

    @PostMapping("/{foodItemId}")
    public ResponseEntity<Review> addReview(@PathVariable String foodItemId,
                                             @RequestBody Review review,
                                             Authentication auth) {
        review.setFoodItemId(foodItemId);
        review.setTimestamp(System.currentTimeMillis());
        if (review.getUserId() == null || review.getUserId().isEmpty()) {
            review.setUserId(auth.getName());
        }
        Review saved = reviewRepository.save(review);

        // Update food item average rating
        List<Review> allReviews = reviewRepository.findByFoodItemId(foodItemId);
        float avgRating = (float) allReviews.stream()
                .mapToDouble(r -> r.getRating() != null ? r.getRating() : 0)
                .average().orElse(0);
        foodItemRepository.findById(foodItemId).ifPresent(item -> {
            item.setRating(avgRating);
            item.setReviewCount(allReviews.size());
            foodItemRepository.save(item);
        });

        return ResponseEntity.ok(saved);
    }
}
