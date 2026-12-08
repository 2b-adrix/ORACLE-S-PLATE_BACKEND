package com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto;

import java.math.BigDecimal;

public record DeliveryCompleteRequest(
        String otp,
        BigDecimal codCollectedAmount
) {
}
