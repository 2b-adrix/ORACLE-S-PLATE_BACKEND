package com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto;

import jakarta.validation.constraints.NotBlank;

public record AssignDriverRequest(
        @NotBlank(message = "deliveryPartnerId is required")
        String deliveryPartnerId,
        String reason
) {
}
