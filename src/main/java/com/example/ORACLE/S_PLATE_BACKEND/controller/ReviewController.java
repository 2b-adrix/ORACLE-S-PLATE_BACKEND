package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Review;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.ReviewRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    private final ReviewRepository reviewRepository;
    private final FoodItemRepository foodItemRepository;
    private final UserRepository userRepository;

    public ReviewController(ReviewRepository reviewRepository,
                            FoodItemRepository foodItemRepository,
                            UserRepository userRepository) {
        this.reviewRepository = reviewRepository;
        this.foodItemRepository = foodItemRepository;
        this.userRepository = userRepository;
    }

    @GetMapping("/{foodItemId}")
    public List<Review> getReviews(@PathVariable String foodItemId) {
        return reviewRepository.findByFoodItemId(foodItemId);
    }

    @PostMapping("/{foodItemId}")
    public ResponseEntity<Review> addReview(@PathVariable String foodItemId,
                                            @RequestBody Review review,
                                            Authentication auth) {
        if (!foodItemRepository.existsById(foodItemId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND", "Food item not found");
        }
        review.setId(null);
        review.setFoodItemId(foodItemId);
        review.setUserId(auth.getName());
        review.setTimestamp(System.currentTimeMillis());
        userRepository.findById(auth.getName()).ifPresent(u -> {
            if (review.getUserName() == null || review.getUserName().isBlank()) {
                review.setUserName(u.getName());
            }
        });
        Review saved = reviewRepository.save(review);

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
