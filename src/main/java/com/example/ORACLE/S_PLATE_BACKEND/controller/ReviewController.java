package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Review;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.ReviewRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    private final ReviewRepository reviewRepository;
    private final FoodItemRepository foodItemRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    public ReviewController(ReviewRepository reviewRepository,
                            FoodItemRepository foodItemRepository,
                            OrderRepository orderRepository,
                            UserRepository userRepository) {
        this.reviewRepository = reviewRepository;
        this.foodItemRepository = foodItemRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
    }

    @GetMapping("/{foodItemId}")
    public List<Review> getReviews(@PathVariable String foodItemId) {
        return reviewRepository.findByFoodItemId(foodItemId);
    }

    @PostMapping("/{foodItemId}")
    @PreAuthorize("hasRole('BUYER')")
    @Transactional
    public ResponseEntity<Review> addReview(@PathVariable String foodItemId,
                                            @RequestBody Review request,
                                            Authentication auth) {
        if (!foodItemRepository.existsById(foodItemId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND", "Food item not found");
        }
        if (request == null || request.getOrderId() == null || request.getOrderId().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ORDER_ID_REQUIRED",
                    "A delivered orderId containing this item is required to submit a review");
        }
        if (request.getRating() == null || request.getRating() < 1.0f || request.getRating() > 5.0f) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RATING", "Rating must be between 1.0 and 5.0");
        }

        String userId = auth.getName();
        String orderId = request.getOrderId().trim();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        if (!userId.equals(order.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You can only review your own orders");
        }
        if (!"DELIVERED".equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ORDER_NOT_DELIVERED", "Only delivered orders can be reviewed");
        }
        boolean itemInOrder = order.getItems() != null && order.getItems().stream()
                .anyMatch(item -> foodItemId.equals(item.getFoodItemId()));
        if (!itemInOrder) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FOOD_ITEM_NOT_IN_ORDER",
                    "The reviewed food item does not belong to this order");
        }
        if (reviewRepository.existsByOrderIdAndUserId(orderId, userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "REVIEW_ALREADY_EXISTS", "You already reviewed this order");
        }

        String userName = userRepository.findById(userId).map(User::getName).orElse("Customer");

        Review review = new Review();
        review.setFoodItemId(foodItemId);
        review.setOrderId(orderId);
        review.setRestaurantId(order.getRestaurantId());
        review.setUserId(userId);
        review.setUserName(userName);
        review.setRating(request.getRating());
        review.setComment(request.getComment() != null ? request.getComment().trim() : "");
        review.setTimestamp(System.currentTimeMillis());
        review.setCreatedAt(Instant.now());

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
