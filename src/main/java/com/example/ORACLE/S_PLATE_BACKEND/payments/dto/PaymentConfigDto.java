package com.example.ORACLE.S_PLATE_BACKEND.payments.dto;

public record PaymentConfigDto(
        boolean onlinePaymentsEnabled,
        String keyId,
        String currency,
        boolean routeEnabled,
        boolean razorpayXEnabled,
        String mode
) {
}
