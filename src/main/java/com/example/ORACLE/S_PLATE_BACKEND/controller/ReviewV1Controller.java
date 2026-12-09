package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Review;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.ReviewRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reviews")
public class ReviewV1Controller {

    public record CreateOrderReviewRequest(
            @NotNull @DecimalMin("1.0") @DecimalMax("5.0") Float rating,
            @Size(max = 1000) String comment,
            String foodItemId
    ) {}

    public record RestaurantReviewsSummaryDto(
            String restaurantId,
            double averageRating,
            int reviewCount,
            List<Review> reviews
    ) {}

    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final FoodItemRepository foodItemRepository;
    private final RestaurantRepository restaurantRepository;

    public ReviewV1Controller(ReviewRepository reviewRepository,
                              OrderRepository orderRepository,
                              UserRepository userRepository,
                              FoodItemRepository foodItemRepository,
                              RestaurantRepository restaurantRepository) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.foodItemRepository = foodItemRepository;
        this.restaurantRepository = restaurantRepository;
    }

    @PostMapping("/orders/{orderId}")
    @PreAuthorize("hasRole('BUYER')")
    @Transactional
    public ResponseEntity<Review> submitOrderReview(@PathVariable String orderId,
                                                    @Valid @RequestBody CreateOrderReviewRequest request,
                                                    Authentication auth) {
        String userId = auth.getName();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (!userId.equals(order.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You can only review your own orders");
        }
        if (!"DELIVERED".equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ORDER_NOT_DELIVERED", "Only delivered orders can be reviewed");
        }
        if (reviewRepository.existsByOrderIdAndUserId(orderId, userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "REVIEW_ALREADY_EXISTS", "You already reviewed this order");
        }

        String userName = userRepository.findById(userId).map(User::getName).orElse("Customer");
        final String requestedFoodItemId = request.foodItemId() != null ? request.foodItemId().trim() : null;
        final String resolvedFoodItemId;
        if (requestedFoodItemId != null && !requestedFoodItemId.isBlank()) {
            boolean belongsToOrder = order.getItems() != null && order.getItems().stream()
                    .anyMatch(item -> requestedFoodItemId.equals(item.getFoodItemId()));
            if (!belongsToOrder) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "FOOD_ITEM_NOT_IN_ORDER",
                        "Reviewed food item does not belong to this order"
                );
            }
            resolvedFoodItemId = requestedFoodItemId;
        } else if (order.getItems() != null && !order.getItems().isEmpty()) {
            resolvedFoodItemId = order.getItems().get(0).getFoodItemId();
        } else {
            resolvedFoodItemId = null;
        }

        Review review = new Review();
        review.setOrderId(orderId);
        review.setRestaurantId(order.getRestaurantId());
        review.setFoodItemId(resolvedFoodItemId);
        review.setUserId(userId);
        review.setUserName(userName);
        review.setRating(request.rating());
        review.setComment(request.comment() != null ? request.comment().trim() : "");
        review.setTimestamp(System.currentTimeMillis());
        review.setCreatedAt(Instant.now());

        Review saved = reviewRepository.save(review);

        if (resolvedFoodItemId != null && !resolvedFoodItemId.isBlank()) {
            List<Review> itemReviews = reviewRepository.findByFoodItemId(resolvedFoodItemId);
            float avgRating = (float) itemReviews.stream()
                    .mapToDouble(r -> r.getRating() != null ? r.getRating() : 0.0)
                    .average().orElse(0.0);
            foodItemRepository.findById(resolvedFoodItemId).ifPresent(item -> {
                item.setRating(avgRating);
                item.setReviewCount(itemReviews.size());
                foodItemRepository.save(item);
            });
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/restaurants/{restaurantId}")
    public RestaurantReviewsSummaryDto getRestaurantReviews(@PathVariable String restaurantId) {
        List<Review> reviews = reviewRepository.findByRestaurantIdOrderByCreatedAtDesc(restaurantId);
        double avg = reviews.stream()
                .mapToDouble(r -> r.getRating() != null ? r.getRating() : 0.0)
                .average()
                .orElse(0.0);
        return new RestaurantReviewsSummaryDto(restaurantId, Math.round(avg * 10.0) / 10.0, reviews.size(), reviews);
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Review> getOrderReview(@PathVariable String orderId, Authentication auth) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        boolean isAdmin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        boolean isBuyer = auth.getName().equals(order.getUserId());
        boolean isSellerOwner = order.getRestaurantId() != null && restaurantRepository.findById(order.getRestaurantId())
                .map(r -> auth.getName().equals(r.getOwnerUserId()))
                .orElse(false);
        if (!isAdmin && !isBuyer && !isSellerOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have access to this order's review");
        }
        return reviewRepository.findByOrderId(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
