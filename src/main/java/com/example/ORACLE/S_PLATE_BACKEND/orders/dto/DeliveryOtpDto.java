package com.example.ORACLE.S_PLATE_BACKEND.orders.dto;

public record DeliveryOtpDto(
        String orderId,
        String orderNumber,
        String deliveryOtp
) {
}
