package com.example.ORACLE.S_PLATE_BACKEND.restaurant.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.CreateRestaurantRequest;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.RestaurantDto;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.UpdateRestaurantRequest;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.service.RestaurantService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/seller/restaurants")
@PreAuthorize("hasRole('SELLER')")
public class SellerRestaurantController {

    private final RestaurantService restaurantService;

    public SellerRestaurantController(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @GetMapping
    public List<RestaurantDto> listMyRestaurants(Authentication auth) {
        return restaurantService.listSellerRestaurants(auth.getName());
    }

    @PostMapping
    public ResponseEntity<RestaurantDto> createRestaurant(@Valid @RequestBody CreateRestaurantRequest request,
                                                          Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(restaurantService.createSellerRestaurant(auth.getName(), request));
    }

    @PutMapping("/{restaurantId}")
    public RestaurantDto updateRestaurant(@PathVariable String restaurantId,
                                          @RequestBody UpdateRestaurantRequest request,
                                          Authentication auth) {
        return restaurantService.updateSellerRestaurant(auth.getName(), restaurantId, request);
    }

    @PatchMapping("/{restaurantId}/online")
    public RestaurantDto toggleOnline(@PathVariable String restaurantId,
                                      @RequestBody Map<String, Boolean> body,
                                      Authentication auth) {
        Boolean isOnline = body.get("isOnline");
        if (isOnline == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_ONLINE_FLAG", "isOnline boolean is required");
        }
        return restaurantService.toggleOnlineStatus(auth.getName(), restaurantId, isOnline);
    }
}
