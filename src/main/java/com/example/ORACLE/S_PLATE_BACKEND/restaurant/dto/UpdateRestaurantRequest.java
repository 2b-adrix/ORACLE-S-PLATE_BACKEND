package com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto;

public record UpdateRestaurantRequest(
        String name,
        String description,
        String cityId,
        String address,
        Double lat,
        Double lng,
        String phone,
        String openingTime,
        String closingTime,
        String documentUrl
) {
}
