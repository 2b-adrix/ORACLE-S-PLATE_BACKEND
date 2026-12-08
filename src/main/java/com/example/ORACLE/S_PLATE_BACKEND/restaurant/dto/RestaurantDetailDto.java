package com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.FoodItemDto;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.MenuCategoryDto;

import java.util.List;

public record RestaurantDetailDto(
        RestaurantDto restaurant,
        List<MenuCategoryDto> categories,
        List<FoodItemDto> items
) {
}
