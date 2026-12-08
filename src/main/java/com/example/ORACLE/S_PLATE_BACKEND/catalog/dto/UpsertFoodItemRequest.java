package com.example.ORACLE.S_PLATE_BACKEND.catalog.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpsertFoodItemRequest(
        @NotBlank(message = "Item name is required")
        String name,
        String description,
        @NotNull(message = "Price is required")
        @DecimalMin(value = "1.0", message = "Price must be at least 1.0")
        Double price,
        String imageUrl,
        String categoryId,
        String category,
        Boolean isVeg,
        Boolean isAvailable
) {
}
