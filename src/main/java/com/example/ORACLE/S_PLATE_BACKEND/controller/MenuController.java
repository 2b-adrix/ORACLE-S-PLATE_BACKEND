package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/menu")
public class MenuController {

    private final FoodItemRepository foodItemRepository;

    public MenuController(FoodItemRepository foodItemRepository) {
        this.foodItemRepository = foodItemRepository;
    }

    @GetMapping
    public List<FoodItem> getAllMenuItems() {
        return foodItemRepository.findAll();
    }

    @GetMapping("/seller/{sellerId}")
    public List<FoodItem> getMenuBySeller(@PathVariable String sellerId) {
        return foodItemRepository.findBySellerId(sellerId);
    }

    @GetMapping("/search")
    public List<FoodItem> searchMenuItems(@RequestParam String q) {
        return foodItemRepository.findByNameContainingIgnoreCase(q);
    }

    @GetMapping("/{id}")
    public ResponseEntity<FoodItem> getMenuItem(@PathVariable String id) {
        return foodItemRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SELLER', 'ADMIN')")
    public ResponseEntity<FoodItem> addMenuItem(@RequestBody FoodItem foodItem, Authentication auth) {
        boolean isAdmin = hasAdminRole(auth);
        if (!isAdmin || foodItem.getSellerId() == null || foodItem.getSellerId().isBlank()) {
            foodItem.setSellerId(auth.getName());
        }
        foodItem.setRating(0f);
        foodItem.setReviewCount(0);
        return ResponseEntity.ok(foodItemRepository.save(foodItem));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SELLER', 'ADMIN')")
    public ResponseEntity<FoodItem> updateMenuItem(@PathVariable String id,
                                                   @RequestBody FoodItem updated,
                                                   Authentication auth) {
        return foodItemRepository.findById(id).map(item -> {
            if (!auth.getName().equals(item.getSellerId()) && !hasAdminRole(auth)) {
                return ResponseEntity.status(403).<FoodItem>build();
            }
            item.setName(updated.getName());
            item.setDescription(updated.getDescription());
            item.setPrice(updated.getPrice());
            item.setImageUrl(updated.getImageUrl());
            item.setCategory(updated.getCategory());
            return ResponseEntity.ok(foodItemRepository.save(item));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SELLER', 'ADMIN')")
    public ResponseEntity<?> deleteMenuItem(@PathVariable String id, Authentication auth) {
        return foodItemRepository.findById(id).map(item -> {
            if (!auth.getName().equals(item.getSellerId()) && !hasAdminRole(auth)) {
                return ResponseEntity.status(403).build();
            }
            foodItemRepository.deleteById(id);
            return ResponseEntity.ok().build();
        }).orElse(ResponseEntity.notFound().build());
    }

    private boolean hasAdminRole(Authentication auth) {
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
