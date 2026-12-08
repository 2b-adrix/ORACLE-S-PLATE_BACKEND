package com.example.ORACLE.S_PLATE_BACKEND.restaurant.controller;

import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.RestaurantDto;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.service.RestaurantService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/restaurants")
@PreAuthorize("hasRole('ADMIN')")
public class AdminRestaurantController {

    private final RestaurantService restaurantService;

    public AdminRestaurantController(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @GetMapping
    public List<RestaurantDto> listRestaurants(@RequestParam(required = false) String status,
                                               @RequestParam(required = false) String cityId) {
        return restaurantService.adminListRestaurants(status, cityId);
    }

    @PostMapping("/{restaurantId}/approve")
    public RestaurantDto approve(@PathVariable String restaurantId,
                                 Authentication auth,
                                 HttpServletRequest httpRequest) {
        return restaurantService.adminApproveRestaurant(auth.getName(), restaurantId, httpRequest.getRemoteAddr());
    }

    @PostMapping("/{restaurantId}/reject")
    public RestaurantDto reject(@PathVariable String restaurantId,
                                @RequestBody(required = false) Map<String, String> body,
                                Authentication auth,
                                HttpServletRequest httpRequest) {
        String reason = body != null ? body.get("reason") : null;
        return restaurantService.adminRejectRestaurant(auth.getName(), restaurantId, reason, httpRequest.getRemoteAddr());
    }
}
