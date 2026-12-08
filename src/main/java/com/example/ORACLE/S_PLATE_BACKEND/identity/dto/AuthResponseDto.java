package com.example.ORACLE.S_PLATE_BACKEND.identity.dto;

import java.util.List;

public record AuthResponseDto(
        String token,
        String accessToken,
        String refreshToken,
        String uid,
        String id,
        String email,
        String name,
        String role,
        String status,
        String profileImage,
        List<String> roles,
        UserDto user
) {
    public static AuthResponseDto of(String accessToken, String refreshToken, UserDto user, List<String> approvedRoles, String primaryRole) {
        return new AuthResponseDto(
                accessToken,
                accessToken,
                refreshToken,
                user.id(),
                user.id(),
                user.email(),
                user.name(),
                primaryRole,
                user.status(),
                user.profileImage(),
                approvedRoles,
                user
        );
    }
}
