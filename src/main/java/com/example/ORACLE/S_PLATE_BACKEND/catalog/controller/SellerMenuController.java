package com.example.ORACLE.S_PLATE_BACKEND.catalog.controller;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.FoodItemDto;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.MenuCategoryDto;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.UpsertCategoryRequest;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.UpsertFoodItemRequest;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.CatalogService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.RestaurantDetailDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/seller")
@PreAuthorize("hasRole('SELLER')")
public class SellerMenuController {

    private final CatalogService catalogService;

    public SellerMenuController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/restaurants/{restaurantId}/menu")
    public RestaurantDetailDto getRestaurantMenu(@PathVariable String restaurantId, Authentication auth) {
        return catalogService.getSellerRestaurantMenu(auth.getName(), restaurantId);
    }

    @PostMapping("/restaurants/{restaurantId}/categories")
    public ResponseEntity<MenuCategoryDto> createCategory(@PathVariable String restaurantId,
                                                          @Valid @RequestBody UpsertCategoryRequest request,
                                                          Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(catalogService.createCategory(auth.getName(), restaurantId, request));
    }

    @PostMapping("/restaurants/{restaurantId}/menu")
    public ResponseEntity<FoodItemDto> addFoodItem(@PathVariable String restaurantId,
                                                   @Valid @RequestBody UpsertFoodItemRequest request,
                                                   Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(catalogService.createFoodItem(auth.getName(), restaurantId, request));
    }

    @PutMapping("/menu/{foodItemId}")
    public FoodItemDto updateFoodItem(@PathVariable String foodItemId,
                                      @Valid @RequestBody UpsertFoodItemRequest request,
                                      Authentication auth) {
        return catalogService.updateFoodItem(auth.getName(), foodItemId, request);
    }

    @PatchMapping("/menu/{foodItemId}/availability")
    public FoodItemDto setAvailability(@PathVariable String foodItemId,
                                       @RequestBody Map<String, Boolean> body,
                                       Authentication auth) {
        Boolean isAvailable = body.get("isAvailable");
        if (isAvailable == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_AVAILABILITY", "isAvailable boolean is required");
        }
        return catalogService.setAvailability(auth.getName(), foodItemId, isAvailable);
    }

    @DeleteMapping("/menu/{foodItemId}")
    public ResponseEntity<Void> deleteFoodItem(@PathVariable String foodItemId, Authentication auth) {
        catalogService.deleteFoodItem(auth.getName(), foodItemId);
        return ResponseEntity.noContent().build();
    }
}
