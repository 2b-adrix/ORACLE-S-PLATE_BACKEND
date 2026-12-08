package com.example.ORACLE.S_PLATE_BACKEND.support.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateSupportTicketStatusRequest(
        @NotBlank String status,
        String assignedAdminId
) {
}
