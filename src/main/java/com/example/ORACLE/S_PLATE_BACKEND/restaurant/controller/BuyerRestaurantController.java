package com.example.ORACLE.S_PLATE_BACKEND.restaurant.controller;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.CatalogService;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.RestaurantDetailDto;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.RestaurantDto;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.service.RestaurantService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/restaurants")
public class BuyerRestaurantController {

    private final RestaurantService restaurantService;
    private final CatalogService catalogService;

    public BuyerRestaurantController(RestaurantService restaurantService, CatalogService catalogService) {
        this.restaurantService = restaurantService;
        this.catalogService = catalogService;
    }

    @GetMapping
    public List<RestaurantDto> listRestaurants(@RequestParam(required = false) String cityId,
                                               @RequestParam(required = false) String q) {
        return restaurantService.listBuyerRestaurants(cityId, q);
    }

    @GetMapping("/{restaurantId}")
    public RestaurantDetailDto getRestaurant(@PathVariable String restaurantId) {
        return catalogService.getBuyerRestaurantDetails(restaurantId);
    }
}
