package com.example.ORACLE.S_PLATE_BACKEND.catalog.dto;

public record MenuCategoryDto(
        String id,
        String restaurantId,
        String name,
        Integer displayOrder,
        Boolean isActive
) {
}
