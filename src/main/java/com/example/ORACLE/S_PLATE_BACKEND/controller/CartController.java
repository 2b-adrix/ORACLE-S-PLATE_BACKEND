package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.CartItem;
import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.CartItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cart")
@PreAuthorize("hasRole('ADMIN') or #userId == authentication.name")
public class CartController {

    private final CartItemRepository cartItemRepository;
    private final FoodItemRepository foodItemRepository;

    public CartController(CartItemRepository cartItemRepository, FoodItemRepository foodItemRepository) {
        this.cartItemRepository = cartItemRepository;
        this.foodItemRepository = foodItemRepository;
    }

    @GetMapping("/{userId}")
    public List<CartItem> getCart(@PathVariable String userId) {
        return cartItemRepository.findByUserId(userId);
    }

    @PostMapping("/{userId}")
    public ResponseEntity<CartItem> addToCart(@PathVariable String userId,
                                              @RequestBody CartItem cartItem) {
        cartItem.setUserId(userId);
        if (cartItem.getFoodItemId() != null && !cartItem.getFoodItemId().isBlank()) {
            FoodItem food = foodItemRepository.findById(cartItem.getFoodItemId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND", "Food item not found"));
            cartItem.setName(food.getName());
            cartItem.setPrice(food.getPrice());
            cartItem.setImageUrl(food.getImageUrl());
            cartItem.setSellerId(food.getSellerId());
        }
        int addedQty = (cartItem.getQuantity() == null || cartItem.getQuantity() <= 0) ? 1 : cartItem.getQuantity();
        cartItem.setQuantity(addedQty);

        List<CartItem> existing = cartItemRepository.findByUserId(userId);
        for (CartItem item : existing) {
            if (item.getFoodItemId() != null && item.getFoodItemId().equals(cartItem.getFoodItemId())) {
                item.setQuantity(item.getQuantity() + addedQty);
                return ResponseEntity.ok(cartItemRepository.save(item));
            }
        }
        return ResponseEntity.ok(cartItemRepository.save(cartItem));
    }

    @PutMapping("/{userId}/{itemId}")
    public ResponseEntity<CartItem> updateQuantity(@PathVariable String userId,
                                                   @PathVariable String itemId,
                                                   @RequestBody Map<String, Integer> body) {
        return cartItemRepository.findById(itemId).map(item -> {
            if (!userId.equals(item.getUserId())) {
                return ResponseEntity.status(403).<CartItem>build();
            }
            int qty = body.getOrDefault("quantity", 1);
            if (qty <= 0) {
                cartItemRepository.delete(item);
                return ResponseEntity.ok(item);
            }
            item.setQuantity(qty);
            return ResponseEntity.ok(cartItemRepository.save(item));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{userId}/{itemId}")
    @Transactional
    public ResponseEntity<?> removeFromCart(@PathVariable String userId,
                                            @PathVariable String itemId) {
        return cartItemRepository.findById(itemId).map(item -> {
            if (!userId.equals(item.getUserId())) {
                return ResponseEntity.status(403).build();
            }
            cartItemRepository.deleteById(itemId);
            return ResponseEntity.ok().build();
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{userId}")
    @Transactional
    public ResponseEntity<?> clearCart(@PathVariable String userId) {
        cartItemRepository.deleteByUserId(userId);
        return ResponseEntity.ok().build();
    }
}
