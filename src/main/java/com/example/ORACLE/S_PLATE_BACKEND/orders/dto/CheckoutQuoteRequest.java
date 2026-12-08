package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

public record CheckoutQuoteRequest(
        String addressId,
        Double deliveryLat,
        Double deliveryLng
) {
}
