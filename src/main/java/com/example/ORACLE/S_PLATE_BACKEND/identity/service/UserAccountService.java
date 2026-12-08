package com.example.ORACLE.S_PLATE_BACKEND.identity.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.*;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UpdateProfileRequest;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UserDto;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class UserAccountService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuthService authService;
    private final AuditService auditService;

    public UserAccountService(UserRepository userRepository,
                              UserRoleRepository userRoleRepository,
                              RefreshTokenRepository refreshTokenRepository,
                              AuthService authService,
                              AuditService auditService) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.authService = authService;
        this.auditService = auditService;
    }

    public UserDto getProfile(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        return authService.toUserDto(user);
    }

    @Transactional
    public UserDto updateProfile(String userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        if (request.name() != null && !request.name().isBlank()) {
            user.setName(request.name().trim());
        }
        if (request.phone() != null) {
            user.setPhone(request.phone().trim());
        }
        if (request.profileImage() != null) {
            user.setProfileImage(request.profileImage().trim());
        }
        user.setUpdatedAt(Instant.now());
        return authService.toUserDto(userRepository.save(user));
    }

    public List<UserDto> listUsers(String roleFilter, String statusFilter) {
        RoleType roleType = RoleType.fromStringOrNull(roleFilter);
        return userRepository.findAll().stream()
                .map(authService::toUserDto)
                .filter(dto -> roleType == null || dto.roles().stream()
                        .anyMatch(r -> r.role().equalsIgnoreCase(roleType.name())))
                .filter(dto -> statusFilter == null || statusFilter.isBlank()
                        || statusFilter.equalsIgnoreCase(dto.accountStatus())
                        || statusFilter.equalsIgnoreCase(dto.status())
                        || dto.roles().stream().anyMatch(r -> r.approvalStatus().equalsIgnoreCase(statusFilter)))
                .toList();
    }

    @Transactional
    public UserDto updateAccountStatus(String adminId, String targetUserId, String newStatusRaw, String ipAddress) {
        AccountStatus newStatus;
        try {
            newStatus = AccountStatus.valueOf(newStatusRaw.trim().toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACCOUNT_STATUS", "Invalid account status");
        }
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        user.setAccountStatus(newStatus.name());
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);

        if (newStatus != AccountStatus.ACTIVE) {
            List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedAtIsNull(targetUserId);
            Instant now = Instant.now();
            active.forEach(rt -> rt.setRevokedAt(now));
            refreshTokenRepository.saveAll(active);
        }

        auditService.record(adminId, "ADMIN", "UPDATE_ACCOUNT_STATUS", "USER", targetUserId,
                "{\"accountStatus\":\"" + newStatus.name() + "\"}", ipAddress);
        return authService.toUserDto(user);
    }

    @Transactional
    public UserDto approveRole(String adminId, String targetUserId, RoleType roleType, boolean approved, String ipAddress) {
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        UserRole userRole = userRoleRepository.findByUserIdAndRole(targetUserId, roleType.name())
                .orElseGet(() -> {
                    UserRole ur = new UserRole();
                    ur.setUserId(targetUserId);
                    ur.setRole(roleType.name());
                    return ur;
                });

        RoleApprovalStatus nextStatus = approved ? RoleApprovalStatus.APPROVED : RoleApprovalStatus.REJECTED;
        userRole.setApprovalStatus(nextStatus.name());
        userRole.setApprovedBy(adminId);
        userRole.setApprovedAt(Instant.now());
        userRoleRepository.save(userRole);

        if (roleType.legacyName().equalsIgnoreCase(user.getRole())) {
            user.setStatus(approved ? "approved" : "rejected");
            user.setUpdatedAt(Instant.now());
            userRepository.save(user);
        }

        auditService.record(adminId, "ADMIN", approved ? "APPROVE_ROLE" : "REJECT_ROLE", "USER", targetUserId,
                "{\"role\":\"" + roleType.name() + "\",\"status\":\"" + nextStatus.name() + "\"}", ipAddress);
        return authService.toUserDto(user);
    }
}
