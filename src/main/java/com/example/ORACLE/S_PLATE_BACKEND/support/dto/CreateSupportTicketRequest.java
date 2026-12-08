package com.example.ORACLE.S_PLATE_BACKEND.support.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateSupportTicketRequest(
        @NotBlank @Size(max = 64) String category,
        String orderId,
        @NotBlank @Size(max = 255) String subject,
        @NotBlank @Size(max = 4000) String description
) {
}
