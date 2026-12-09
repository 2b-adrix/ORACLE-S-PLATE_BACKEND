package com.example.ORACLE.S_PLATE_BACKEND.identity.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.*;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.security.JwtUtil;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final BuyerProfileRepository buyerProfileRepository;
    private final SellerProfileRepository sellerProfileRepository;
    private final DeliveryProfileRepository deliveryProfileRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final EmailNotificationService emailNotificationService;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final AuditService auditService;

    public AuthService(UserRepository userRepository,
                       UserRoleRepository userRoleRepository,
                       BuyerProfileRepository buyerProfileRepository,
                       SellerProfileRepository sellerProfileRepository,
                       DeliveryProfileRepository deliveryProfileRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       EmailVerificationTokenRepository emailVerificationTokenRepository,
                       EmailNotificationService emailNotificationService,
                       PasswordEncoder passwordEncoder,
                       JwtUtil jwtUtil,
                       AuditService auditService) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.buyerProfileRepository = buyerProfileRepository;
        this.sellerProfileRepository = sellerProfileRepository;
        this.deliveryProfileRepository = deliveryProfileRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.emailVerificationTokenRepository = emailVerificationTokenRepository;
        this.emailNotificationService = emailNotificationService;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.auditService = auditService;
    }

    @Transactional
    public AuthResponseDto register(RegisterRequest request, String ipAddress) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_IN_USE", "Email is already registered");
        }

        RoleType requestedRole = (request.role() == null || request.role().isBlank())
                ? RoleType.BUYER
                : RoleType.fromStringOrNull(request.role());

        if (requestedRole == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Unsupported role requested");
        }
        if (requestedRole == RoleType.ADMIN) {
            auditService.record(null, "PUBLIC", "BLOCKED_ADMIN_SIGNUP", "USER", normalizedEmail, null, ipAddress);
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_SIGNUP_FORBIDDEN", "Admin accounts cannot be self-registered");
        }

        RoleApprovalStatus approvalStatus = (requestedRole == RoleType.BUYER)
                ? RoleApprovalStatus.APPROVED
                : RoleApprovalStatus.PENDING;

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(normalizedEmail);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setPhone(request.phone());
        user.setRole(requestedRole.legacyName());
        user.setStatus(approvalStatus == RoleApprovalStatus.APPROVED ? "approved" : "pending");
        user.setAccountStatus(AccountStatus.ACTIVE.name());
        user.setEmailVerified(false);
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        User savedUser = userRepository.save(user);

        issueVerificationToken(savedUser);

        UserRole userRole = new UserRole();
        userRole.setUserId(savedUser.getId());
        userRole.setRole(requestedRole.name());
        userRole.setApprovalStatus(approvalStatus.name());
        if (approvalStatus == RoleApprovalStatus.APPROVED) {
            userRole.setApprovedAt(Instant.now());
        }
        userRoleRepository.save(userRole);

        ensureRoleProfile(savedUser.getId(), requestedRole, request.cityId(), request.businessName(),
                request.vehicleType(), request.vehicleNumber(), request.licenseNumber());

        UserDto userDto = toUserDto(savedUser);
        if (approvalStatus == RoleApprovalStatus.PENDING) {
            return AuthResponseDto.of("", "", userDto, List.of(), requestedRole.legacyName());
        }

        List<String> approvedRoles = List.of(requestedRole.name());
        String accessToken = jwtUtil.generateAccessToken(
                savedUser.getId(), savedUser.getEmail(), requestedRole.legacyName(),
                approvedRoles, savedUser.getAccountStatus()
        );
        String refreshToken = issueRefreshToken(savedUser.getId(), request.deviceInfo());
        return AuthResponseDto.of(accessToken, refreshToken, userDto, approvedRoles, requestedRole.legacyName());
    }

    @Transactional
    public AuthResponseDto login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
        }

        if (user.getDeletedAt() != null
                || (user.getAccountStatus() != null && !AccountStatus.ACTIVE.name().equalsIgnoreCase(user.getAccountStatus()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "Account is not active");
        }

        return issueAuthForUser(user, RoleType.fromStringOrNull(request.role()), request.deviceInfo());
    }

    public AuthResponseDto issueAuthForUser(User user, RoleType requestedFlavorRole, String deviceInfo) {
        if (user.getDeletedAt() != null
                || (user.getAccountStatus() != null && !AccountStatus.ACTIVE.name().equalsIgnoreCase(user.getAccountStatus()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "Account is not active");
        }

        List<UserRole> roles = ensureUserRolesExist(user);
        List<String> approvedRoles = roles.stream()
                .filter(r -> RoleApprovalStatus.APPROVED.name().equalsIgnoreCase(r.getApprovalStatus()))
                .map(UserRole::getRole)
                .toList();

        if (requestedFlavorRole != null) {
            UserRole matchingRole = roles.stream()
                    .filter(r -> requestedFlavorRole.name().equalsIgnoreCase(r.getRole()))
                    .findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "ROLE_NOT_ASSIGNED",
                            "This account does not hold the " + requestedFlavorRole.name() + " role"));
            if (RoleApprovalStatus.PENDING.name().equalsIgnoreCase(matchingRole.getApprovalStatus())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_PENDING_APPROVAL", "Account is pending admin approval");
            }
            if (RoleApprovalStatus.REJECTED.name().equalsIgnoreCase(matchingRole.getApprovalStatus())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "ROLE_REJECTED", "Role application was rejected");
            }
        } else if (approvedRoles.isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_PENDING_APPROVAL", "Account is pending admin approval");
        }

        String primaryRole = requestedFlavorRole != null
                ? requestedFlavorRole.legacyName()
                : approvedRoles.get(0).toLowerCase(Locale.ROOT);

        String accessToken = jwtUtil.generateAccessToken(
                user.getId(), user.getEmail(), primaryRole, approvedRoles,
                user.getAccountStatus() != null ? user.getAccountStatus() : AccountStatus.ACTIVE.name()
        );
        String refreshToken = issueRefreshToken(user.getId(), deviceInfo);
        return AuthResponseDto.of(accessToken, refreshToken, toUserDto(user), approvedRoles, primaryRole);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponseDto refresh(RefreshTokenRequest request) {
        String tokenHash = jwtUtil.hashRefreshToken(request.refreshToken());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Invalid refresh token"));

        if (existing.getRevokedAt() != null) {
            // Reuse of a revoked token: revoke all active sessions for the user
            List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedAtIsNull(existing.getUserId());
            Instant now = Instant.now();
            for (RefreshToken token : active) {
                token.setRevokedAt(now);
            }
            refreshTokenRepository.saveAll(active);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "TOKEN_REUSE_DETECTED", "Session revoked due to token reuse");
        }

        if (existing.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_TOKEN_EXPIRED", "Refresh token expired");
        }

        User user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "USER_NOT_FOUND", "User no longer exists"));

        if (user.getDeletedAt() != null
                || (user.getAccountStatus() != null && !AccountStatus.ACTIVE.name().equalsIgnoreCase(user.getAccountStatus()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "Account is not active");
        }

        List<UserRole> roles = ensureUserRolesExist(user);
        List<String> approvedRoles = roles.stream()
                .filter(r -> RoleApprovalStatus.APPROVED.name().equalsIgnoreCase(r.getApprovalStatus()))
                .map(UserRole::getRole)
                .toList();

        if (approvedRoles.isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NO_APPROVED_ROLES", "No active approved roles");
        }

        existing.setRevokedAt(Instant.now());
        refreshTokenRepository.save(existing);

        String primaryRole = user.getRole() != null ? user.getRole() : approvedRoles.get(0).toLowerCase(Locale.ROOT);
        String newAccessToken = jwtUtil.generateAccessToken(
                user.getId(), user.getEmail(), primaryRole, approvedRoles,
                user.getAccountStatus() != null ? user.getAccountStatus() : AccountStatus.ACTIVE.name()
        );
        String newRefreshToken = issueRefreshToken(user.getId(),
                request.deviceInfo() != null ? request.deviceInfo() : existing.getDeviceInfo());

        return AuthResponseDto.of(newAccessToken, newRefreshToken, toUserDto(user), approvedRoles, primaryRole);
    }

    @Transactional
    public void logout(String userId, LogoutRequest request) {
        Instant now = Instant.now();
        if (request != null && request.refreshToken() != null && !request.refreshToken().isBlank()) {
            String hash = jwtUtil.hashRefreshToken(request.refreshToken());
            refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
                if (rt.getUserId().equals(userId) && rt.getRevokedAt() == null) {
                    rt.setRevokedAt(now);
                    refreshTokenRepository.save(rt);
                }
            });
            return;
        }
        List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedAtIsNull(userId);
        for (RefreshToken token : active) {
            token.setRevokedAt(now);
        }
        refreshTokenRepository.saveAll(active);
    }

    @Transactional
    public UserDto requestAdditionalRole(String userId, RoleRequest request) {
        RoleType requested = RoleType.fromStringOrNull(request.role());
        if (requested == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Unsupported role");
        }
        if (requested == RoleType.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_ROLE_FORBIDDEN", "Cannot request ADMIN role publicly");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        if (userRoleRepository.findByUserIdAndRole(userId, requested.name()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_ALREADY_REQUESTED", "Role already exists on this account");
        }

        RoleApprovalStatus status = (requested == RoleType.BUYER)
                ? RoleApprovalStatus.APPROVED
                : RoleApprovalStatus.PENDING;

        UserRole userRole = new UserRole();
        userRole.setUserId(userId);
        userRole.setRole(requested.name());
        userRole.setApprovalStatus(status.name());
        if (status == RoleApprovalStatus.APPROVED) {
            userRole.setApprovedAt(Instant.now());
        }
        userRoleRepository.save(userRole);

        ensureRoleProfile(userId, requested, request.cityId(), request.businessName(),
                request.vehicleType(), request.vehicleNumber(), request.licenseNumber());

        return toUserDto(user);
    }

    public UserDto toUserDto(User user) {
        List<UserRoleDto> roleDtos = userRoleRepository.findByUserId(user.getId())
                .stream()
                .map(UserRoleDto::from)
                .toList();
        return UserDto.from(user, roleDtos);
    }

    private List<UserRole> ensureUserRolesExist(User user) {
        if ("admin@oraclesplate.com".equalsIgnoreCase(user.getEmail()) || "admin".equalsIgnoreCase(user.getRole())) {
            user.setRole("admin");
            userRepository.save(user);
            if (userRoleRepository.findByUserIdAndRole(user.getId(), "ADMIN").isEmpty()) {
                UserRole adminUr = new UserRole();
                adminUr.setUserId(user.getId());
                adminUr.setRole("ADMIN");
                adminUr.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
                adminUr.setApprovedAt(Instant.now());
                userRoleRepository.saveAndFlush(adminUr);
            }
        }

        List<UserRole> existing = userRoleRepository.findByUserId(user.getId());
        if (!existing.isEmpty()) {
            return existing;
        }
        RoleType fallback = RoleType.fromStringOrNull(user.getRole());
        if (fallback == null) {
            fallback = RoleType.BUYER;
        }
        UserRole ur = new UserRole();
        ur.setUserId(user.getId());
        ur.setRole(fallback.name());
        boolean pending = "pending".equalsIgnoreCase(user.getStatus()) || "seller_pending".equalsIgnoreCase(user.getRole());
        ur.setApprovalStatus(pending ? RoleApprovalStatus.PENDING.name() : RoleApprovalStatus.APPROVED.name());
        return List.of(userRoleRepository.save(ur));
    }

    public void ensureRoleProfile(String userId, RoleType roleType, String cityId, String businessName,
                                  String vehicleType, String vehicleNumber, String licenseNumber) {
        switch (roleType) {
            case BUYER -> {
                if (!buyerProfileRepository.existsById(userId)) {
                    BuyerProfile bp = new BuyerProfile();
                    bp.setUserId(userId);
                    bp.setDefaultCityId(cityId);
                    buyerProfileRepository.save(bp);
                }
            }
            case SELLER -> {
                if (!sellerProfileRepository.existsById(userId)) {
                    SellerProfile sp = new SellerProfile();
                    sp.setUserId(userId);
                    sp.setBusinessName(businessName);
                    sp.setKycStatus("PENDING");
                    sellerProfileRepository.save(sp);
                }
            }
            case DELIVERY -> {
                if (!deliveryProfileRepository.existsById(userId)) {
                    DeliveryProfile dp = new DeliveryProfile();
                    dp.setUserId(userId);
                    dp.setPartnerCode("DP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
                    dp.setCityId(cityId);
                    dp.setVehicleType(vehicleType);
                    dp.setVehicleNumber(vehicleNumber);
                    dp.setLicenseNumber(licenseNumber);
                    dp.setKycStatus("PENDING");
                    dp.setIsOnline(false);
                    deliveryProfileRepository.save(dp);
                }
            }
            case ADMIN -> {
                // Provisioned manually/via super-admin only
            }
        }
    }

    public String issueVerificationToken(User user) {
        String raw = jwtUtil.generateOpaqueRefreshToken();
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(user.getId());
        token.setTokenHash(jwtUtil.hashRefreshToken(raw));
        token.setCreatedAt(Instant.now());
        token.setExpiresAt(Instant.now().plusSeconds(24 * 60 * 60));
        emailVerificationTokenRepository.save(token);
        emailNotificationService.sendEmailVerificationEmail(user.getEmail(), user.getName(), raw);
        return raw;
    }

    public String issueRefreshToken(String userId, String deviceInfo) {
        String raw = jwtUtil.generateOpaqueRefreshToken();
        RefreshToken entity = new RefreshToken();
        entity.setUserId(userId);
        entity.setTokenHash(jwtUtil.hashRefreshToken(raw));
        entity.setDeviceInfo(deviceInfo);
        entity.setCreatedAt(Instant.now());
        entity.setExpiresAt(Instant.now().plusMillis(jwtUtil.getRefreshExpirationMillis()));
        refreshTokenRepository.save(entity);
        return raw;
    }
}
