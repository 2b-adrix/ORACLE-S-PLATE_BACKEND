package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.entity.CartItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.CartItemRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    @Autowired
    private CartItemRepository cartItemRepository;

    @GetMapping("/{userId}")
    public List<CartItem> getCart(@PathVariable String userId) {
        return cartItemRepository.findByUserId(userId);
    }

    @PostMapping("/{userId}")
    public ResponseEntity<CartItem> addToCart(@PathVariable String userId,
                                               @RequestBody CartItem cartItem) {
        cartItem.setUserId(userId);
        // Check if item already in cart — if so, increment quantity
        List<CartItem> existing = cartItemRepository.findByUserId(userId);
        for (CartItem item : existing) {
            if (item.getFoodItemId() != null && item.getFoodItemId().equals(cartItem.getFoodItemId())) {
                item.setQuantity(item.getQuantity() + 1);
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
            int qty = body.get("quantity");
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
        cartItemRepository.deleteById(itemId);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{userId}")
    @Transactional
    public ResponseEntity<?> clearCart(@PathVariable String userId) {
        cartItemRepository.deleteByUserId(userId);
        return ResponseEntity.ok().build();
    }
}
