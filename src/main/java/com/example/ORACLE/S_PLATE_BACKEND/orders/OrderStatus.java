package com.example.ORACLE.S_PLATE_BACKEND.orders;

import java.util.Locale;

public enum OrderStatus {
    PLACED,
    AWAITING_SELLER,
    ACCEPTED,
    PREPARING,
    READY_FOR_PICKUP,
    PICKED_UP,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED,
    REJECTED;

    public static OrderStatus fromStringOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OrderStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
