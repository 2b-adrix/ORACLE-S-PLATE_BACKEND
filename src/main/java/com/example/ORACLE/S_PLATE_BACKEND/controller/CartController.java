package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.cart.dto.AddCartItemRequest;
import com.example.ORACLE.S_PLATE_BACKEND.cart.service.CartService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.CartItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.CartItemRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cart")
@PreAuthorize("hasRole('BUYER') and #userId == authentication.name")
public class CartController {

    private final CartService cartService;
    private final CartItemRepository cartItemRepository;

    public CartController(CartService cartService, CartItemRepository cartItemRepository) {
        this.cartService = cartService;
        this.cartItemRepository = cartItemRepository;
    }

    @GetMapping("/{userId}")
    public List<CartItem> getCart(@PathVariable String userId, Authentication auth) {
        return cartItemRepository.findByUserId(auth.getName());
    }

    @PostMapping("/{userId}")
    public ResponseEntity<CartItem> addToCart(@PathVariable String userId,
                                              @RequestBody CartItem cartItem,
                                              Authentication auth) {
        if (cartItem == null || cartItem.getFoodItemId() == null || cartItem.getFoodItemId().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FOOD_ITEM_ID_REQUIRED",
                    "Valid foodItemId is required; client-supplied item details are not accepted");
        }
        int qty = (cartItem.getQuantity() == null || cartItem.getQuantity() <= 0) ? 1 : cartItem.getQuantity();
        cartService.addItem(auth.getName(), new AddCartItemRequest(cartItem.getFoodItemId().trim(), qty, false));

        CartItem saved = cartItemRepository.findByUserId(auth.getName()).stream()
                .filter(i -> cartItem.getFoodItemId().trim().equals(i.getFoodItemId()))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "CART_ERROR", "Cart item not persisted"));
        return ResponseEntity.ok(saved);
    }

    @PutMapping("/{userId}/{itemId}")
    public ResponseEntity<CartItem> updateQuantity(@PathVariable String userId,
                                                   @PathVariable String itemId,
                                                   @RequestBody Map<String, Integer> body,
                                                   Authentication auth) {
        int qty = body != null ? body.getOrDefault("quantity", 1) : 1;
        cartService.updateItemQuantity(auth.getName(), itemId, qty);
        if (qty <= 0) {
            return ResponseEntity.ok().build();
        }
        return cartItemRepository.findById(itemId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{userId}/{itemId}")
    public ResponseEntity<?> removeFromCart(@PathVariable String userId,
                                            @PathVariable String itemId,
                                            Authentication auth) {
        cartService.removeItem(auth.getName(), itemId);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<?> clearCart(@PathVariable String userId, Authentication auth) {
        cartService.clearCart(auth.getName());
        return ResponseEntity.ok().build();
    }
}
