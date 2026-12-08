package com.example.ORACLE.S_PLATE_BACKEND.catalog.dto;

import jakarta.validation.constraints.NotBlank;

public record UpsertCategoryRequest(
        @NotBlank(message = "Category name is required")
        String name,
        Integer displayOrder,
        Boolean isActive
) {
}
