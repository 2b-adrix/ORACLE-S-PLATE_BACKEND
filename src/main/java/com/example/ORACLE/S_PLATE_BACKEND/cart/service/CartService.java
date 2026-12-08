package com.example.ORACLE.S_PLATE_BACKEND.cart.service;

import com.example.ORACLE.S_PLATE_BACKEND.cart.Cart;
import com.example.ORACLE.S_PLATE_BACKEND.cart.CartRepository;
import com.example.ORACLE.S_PLATE_BACKEND.cart.dto.AddCartItemRequest;
import com.example.ORACLE.S_PLATE_BACKEND.cart.dto.CartDto;
import com.example.ORACLE.S_PLATE_BACKEND.cart.dto.CartItemDto;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.CartItem;
import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.CartItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class CartService {

    public static final String CART_CONFLICT_MESSAGE =
            "Your cart already contains items from another restaurant. Clear your existing cart and add this item?";

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final FoodItemRepository foodItemRepository;
    private final RestaurantRepository restaurantRepository;

    public CartService(CartRepository cartRepository,
                       CartItemRepository cartItemRepository,
                       FoodItemRepository foodItemRepository,
                       RestaurantRepository restaurantRepository) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.foodItemRepository = foodItemRepository;
        this.restaurantRepository = restaurantRepository;
    }

    public CartDto getCart(String userId) {
        Cart cart = cartRepository.findByUserId(userId).orElse(null);
        List<CartItem> items = cartItemRepository.findByUserId(userId);
        return buildCartDto(cart, items);
    }

    @Transactional
    public CartDto addItem(String userId, AddCartItemRequest request) {
        FoodItem food = foodItemRepository.findById(request.foodItemId().trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND", "Food item not found"));

        if (!Boolean.TRUE.equals(food.getIsAvailable())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ITEM_UNAVAILABLE", food.getName() + " is currently unavailable");
        }
        if (food.getRestaurantId() == null || food.getRestaurantId().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ITEM_MISSING_RESTAURANT", "Food item is not linked to a restaurant");
        }

        Restaurant restaurant = restaurantRepository.findById(food.getRestaurantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Restaurant not found"));
        if (!"APPROVED".equalsIgnoreCase(restaurant.getApprovalStatus()) || !Boolean.TRUE.equals(restaurant.getIsOnline())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESTAURANT_OFFLINE",
                    restaurant.getName() + " is currently offline or unapproved");
        }

        Cart cart = cartRepository.findByUserId(userId).orElseGet(() -> {
            Cart created = new Cart();
            created.setUserId(userId);
            created.setUpdatedAt(Instant.now());
            return cartRepository.save(created);
        });

        List<CartItem> existingItems = cartItemRepository.findByUserId(userId);
        String existingRestaurantId = resolveExistingRestaurantId(cart, existingItems);

        if (!existingItems.isEmpty() && existingRestaurantId != null && !existingRestaurantId.equals(restaurant.getId())) {
            if (!Boolean.TRUE.equals(request.replaceCart())) {
                String existingRestName = restaurantRepository.findById(existingRestaurantId)
                        .map(Restaurant::getName).orElse("another restaurant");
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "CART_RESTAURANT_CONFLICT",
                        CART_CONFLICT_MESSAGE,
                        Map.of(
                                "existingRestaurantId", existingRestaurantId,
                                "existingRestaurantName", existingRestName,
                                "requestedRestaurantId", restaurant.getId(),
                                "requestedRestaurantName", restaurant.getName()
                        )
                );
            }
            cartItemRepository.deleteByUserId(userId);
            cartItemRepository.flush();
            existingItems = List.of();
        }

        cart.setRestaurantId(restaurant.getId());
        cart.setUpdatedAt(Instant.now());
        cartRepository.save(cart);

        int qtyToAdd = request.quantity() != null && request.quantity() > 0 ? request.quantity() : 1;
        CartItem matching = existingItems.stream()
                .filter(i -> food.getId().equals(i.getFoodItemId()))
                .findFirst()
                .orElse(null);

        if (matching != null) {
            matching.setQuantity((matching.getQuantity() != null ? matching.getQuantity() : 0) + qtyToAdd);
            matching.setPrice(food.getPrice());
            matching.setName(food.getName());
            matching.setImageUrl(food.getImageUrl());
            matching.setCartId(cart.getId());
            matching.setRestaurantId(restaurant.getId());
            matching.setSellerId(restaurant.getOwnerUserId());
            cartItemRepository.save(matching);
        } else {
            CartItem item = new CartItem();
            item.setUserId(userId);
            item.setCartId(cart.getId());
            item.setRestaurantId(restaurant.getId());
            item.setFoodItemId(food.getId());
            item.setName(food.getName());
            item.setPrice(food.getPrice());
            item.setImageUrl(food.getImageUrl());
            item.setSellerId(restaurant.getOwnerUserId());
            item.setQuantity(qtyToAdd);
            cartItemRepository.save(item);
        }

        return buildCartDto(cart, cartItemRepository.findByUserId(userId));
    }

    @Transactional
    public CartDto updateItemQuantity(String userId, String cartItemId, int quantity) {
        CartItem item = cartItemRepository.findById(cartItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND", "Cart item not found"));
        if (!userId.equals(item.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this cart item");
        }
        if (quantity <= 0) {
            cartItemRepository.delete(item);
        } else {
            item.setQuantity(quantity);
            cartItemRepository.save(item);
        }
        return syncAndBuildCartDto(userId);
    }

    @Transactional
    public CartDto removeItem(String userId, String cartItemId) {
        CartItem item = cartItemRepository.findById(cartItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND", "Cart item not found"));
        if (!userId.equals(item.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this cart item");
        }
        cartItemRepository.delete(item);
        return syncAndBuildCartDto(userId);
    }

    @Transactional
    public CartDto clearCart(String userId) {
        cartItemRepository.deleteByUserId(userId);
        Cart cart = cartRepository.findByUserId(userId).orElse(null);
        if (cart != null) {
            cart.setRestaurantId(null);
            cart.setUpdatedAt(Instant.now());
            cartRepository.save(cart);
        }
        return new CartDto(cart != null ? cart.getId() : null, null, null, List.of(), 0, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
    }

    private CartDto syncAndBuildCartDto(String userId) {
        List<CartItem> remaining = cartItemRepository.findByUserId(userId);
        Cart cart = cartRepository.findByUserId(userId).orElse(null);
        if (cart != null && remaining.isEmpty()) {
            cart.setRestaurantId(null);
            cart.setUpdatedAt(Instant.now());
            cartRepository.save(cart);
        }
        return buildCartDto(cart, remaining);
    }

    private String resolveExistingRestaurantId(Cart cart, List<CartItem> items) {
        if (items.isEmpty()) {
            return null;
        }
        if (cart.getRestaurantId() != null && !cart.getRestaurantId().isBlank()) {
            return cart.getRestaurantId();
        }
        for (CartItem item : items) {
            if (item.getRestaurantId() != null && !item.getRestaurantId().isBlank()) {
                return item.getRestaurantId();
            }
            if (item.getFoodItemId() != null) {
                String fromFood = foodItemRepository.findById(item.getFoodItemId())
                        .map(FoodItem::getRestaurantId)
                        .orElse(null);
                if (fromFood != null) {
                    return fromFood;
                }
            }
        }
        return null;
    }

    private CartDto buildCartDto(Cart cart, List<CartItem> items) {
        String restaurantId = cart != null ? cart.getRestaurantId() : null;
        if (restaurantId == null && !items.isEmpty()) {
            restaurantId = items.get(0).getRestaurantId();
        }
        String restaurantName = (restaurantId != null && !restaurantId.isBlank())
                ? restaurantRepository.findById(restaurantId).map(Restaurant::getName).orElse(null)
                : null;

        BigDecimal subtotal = BigDecimal.ZERO;
        int totalQty = 0;
        List<CartItemDto> itemDtos = new java.util.ArrayList<>();
        for (CartItem item : items) {
            int qty = item.getQuantity() != null ? item.getQuantity() : 0;
            BigDecimal unit = BigDecimal.valueOf(item.getPrice() != null ? item.getPrice() : 0.0)
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal line = unit.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(line);
            totalQty += qty;
            itemDtos.add(new CartItemDto(
                    item.getId(),
                    item.getFoodItemId(),
                    item.getRestaurantId() != null ? item.getRestaurantId() : restaurantId,
                    item.getName(),
                    unit,
                    qty,
                    line,
                    item.getImageUrl()
            ));
        }

        return new CartDto(
                cart != null ? cart.getId() : null,
                items.isEmpty() ? null : restaurantId,
                items.isEmpty() ? null : restaurantName,
                itemDtos,
                totalQty,
                subtotal.setScale(2, RoundingMode.HALF_UP)
        );
    }
}
