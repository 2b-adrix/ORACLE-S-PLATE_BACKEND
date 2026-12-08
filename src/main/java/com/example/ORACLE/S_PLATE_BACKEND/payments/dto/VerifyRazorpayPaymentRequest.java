package com.example.ORACLE.S_PLATE_BACKEND.payments.dto;

import jakarta.validation.constraints.NotBlank;

public record VerifyRazorpayPaymentRequest(
        @NotBlank(message = "Order ID is required")
        String orderId,
        @NotBlank(message = "Razorpay order ID is required")
        String razorpayOrderId,
        @NotBlank(message = "Razorpay payment ID is required")
        String razorpayPaymentId,
        @NotBlank(message = "Razorpay signature is required")
        String razorpaySignature
) {
}
