package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;

public record UserRoleDto(
        String role,
        String approvalStatus
) {
    public static UserRoleDto from(UserRole entity) {
        return new UserRoleDto(entity.getRole(), entity.getApprovalStatus());
    }
}
