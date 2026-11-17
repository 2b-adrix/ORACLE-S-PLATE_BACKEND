package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/menu")
public class MenuController {

    @Autowired
    private FoodItemRepository foodItemRepository;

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
    public ResponseEntity<FoodItem> addMenuItem(@RequestBody FoodItem foodItem, Authentication auth) {
        // Set seller ID from JWT if not provided
        if (foodItem.getSellerId() == null || foodItem.getSellerId().isEmpty()) {
            foodItem.setSellerId(auth.getName());
        }
        foodItem.setRating(0f);
        foodItem.setReviewCount(0);
        return ResponseEntity.ok(foodItemRepository.save(foodItem));
    }

    @PutMapping("/{id}")
    public ResponseEntity<FoodItem> updateMenuItem(@PathVariable String id,
                                                    @RequestBody FoodItem updated,
                                                    Authentication auth) {
        return foodItemRepository.findById(id).map(item -> {
            // Only seller who owns it (or admin) can update
            if (!item.getSellerId().equals(auth.getName()) &&
                !auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))) {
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
    public ResponseEntity<?> deleteMenuItem(@PathVariable String id, Authentication auth) {
        return foodItemRepository.findById(id).map(item -> {
            foodItemRepository.deleteById(id);
            return ResponseEntity.ok().build();
        }).orElse(ResponseEntity.notFound().build());
    }
}
