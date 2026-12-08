package com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateRestaurantRequest(
        @NotBlank(message = "Restaurant name is required")
        String name,
        String description,
        @NotBlank(message = "City is required")
        String cityId,
        @NotBlank(message = "Address is required")
        String address,
        @NotNull(message = "Latitude is required")
        Double lat,
        @NotNull(message = "Longitude is required")
        Double lng,
        String phone,
        String openingTime,
        String closingTime,
        String documentUrl
) {
}
