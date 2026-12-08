package com.example.ORACLE.S_PLATE_BACKEND.cart.controller;

import com.example.ORACLE.S_PLATE_BACKEND.cart.dto.AddCartItemRequest;
import com.example.ORACLE.S_PLATE_BACKEND.cart.dto.CartDto;
import com.example.ORACLE.S_PLATE_BACKEND.cart.dto.UpdateCartItemRequest;
import com.example.ORACLE.S_PLATE_BACKEND.cart.service.CartService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cart")
@PreAuthorize("hasRole('BUYER')")
public class CartV1Controller {

    private final CartService cartService;

    public CartV1Controller(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartDto getCart(Authentication auth) {
        return cartService.getCart(auth.getName());
    }

    @PostMapping("/items")
    public CartDto addItem(@Valid @RequestBody AddCartItemRequest request, Authentication auth) {
        return cartService.addItem(auth.getName(), request);
    }

    @PutMapping("/items/{cartItemId}")
    public CartDto updateQuantity(@PathVariable String cartItemId,
                                  @Valid @RequestBody UpdateCartItemRequest request,
                                  Authentication auth) {
        return cartService.updateItemQuantity(auth.getName(), cartItemId, request.quantity());
    }

    @DeleteMapping("/items/{cartItemId}")
    public CartDto removeItem(@PathVariable String cartItemId, Authentication auth) {
        return cartService.removeItem(auth.getName(), cartItemId);
    }

    @DeleteMapping
    public CartDto clearCart(Authentication auth) {
        return cartService.clearCart(auth.getName());
    }
}
