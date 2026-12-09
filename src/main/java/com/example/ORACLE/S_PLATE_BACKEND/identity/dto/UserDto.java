package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;

import java.util.List;

public record UserDto(
        String id,
        String uid,
        String name,
        String email,
        String phone,
        String role,
        String status,
        String accountStatus,
        String profileImage,
        boolean emailVerified,
        List<UserRoleDto> roles
) {
    public static UserDto from(User user, List<UserRoleDto> roles) {
        return new UserDto(
                user.getId(),
                user.getId(),
                user.getName() != null ? user.getName() : "",
                user.getEmail() != null ? user.getEmail() : "",
                user.getPhone() != null ? user.getPhone() : "",
                user.getRole() != null ? user.getRole() : "buyer",
                user.getStatus() != null ? user.getStatus() : "approved",
                user.getAccountStatus() != null ? user.getAccountStatus() : "ACTIVE",
                user.getProfileImage() != null ? user.getProfileImage() : "",
                Boolean.TRUE.equals(user.getEmailVerified()),
                roles
        );
    }
}
