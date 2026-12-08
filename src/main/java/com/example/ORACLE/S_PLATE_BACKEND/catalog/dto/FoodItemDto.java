package com.example.ORACLE.S_PLATE_BACKEND.catalog.dto;

public record FoodItemDto(
        String id,
        String restaurantId,
        String restaurantName,
        String sellerId,
        String categoryId,
        String category,
        String name,
        String description,
        Double price,
        String imageUrl,
        Boolean isVeg,
        Boolean isAvailable,
        Float rating,
        Integer reviewCount
) {
}
