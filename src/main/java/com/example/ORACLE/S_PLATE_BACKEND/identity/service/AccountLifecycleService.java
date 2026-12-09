package com.example.ORACLE.S_PLATE_BACKEND.identity.service;

import com.example.ORACLE.S_PLATE_BACKEND.buyer.BuyerAddressRepository;
import com.example.ORACLE.S_PLATE_BACKEND.cart.CartRepository;
import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.DeliveryAssignmentRepository;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.*;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceTokenRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.CartItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import com.example.ORACLE.S_PLATE_BACKEND.security.JwtUtil;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class AccountLifecycleService {

    private static final long RESET_TOKEN_TTL_SECONDS = 15 * 60L;
    private static final long RESEND_COOLDOWN_SECONDS = 60L;

    private static final Set<String> ACTIVE_ORDER_STATUSES = Set.of(
            "PLACED",
            "AWAITING_SELLER",
            "ACCEPTED",
            "PREPARING",
            "READY_FOR_PICKUP",
            "PICKED_UP",
            "OUT_FOR_DELIVERY"
    );

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final BuyerProfileRepository buyerProfileRepository;
    private final SellerProfileRepository sellerProfileRepository;
    private final DeliveryProfileRepository deliveryProfileRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final EmailVerificationTokenRepository emailVerificationTokenRepository;
    private final AccountDeletionRequestRepository accountDeletionRequestRepository;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final DeliveryAssignmentRepository deliveryAssignmentRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final BuyerAddressRepository buyerAddressRepository;
    private final FcmDeviceTokenRepository fcmDeviceTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final AuthService authService;
    private final EmailNotificationService emailNotificationService;
    private final GoogleTokenVerifierService googleTokenVerifierService;
    private final AuditService auditService;

    public AccountLifecycleService(
            UserRepository userRepository,
            UserRoleRepository userRoleRepository,
            BuyerProfileRepository buyerProfileRepository,
            SellerProfileRepository sellerProfileRepository,
            DeliveryProfileRepository deliveryProfileRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            EmailVerificationTokenRepository emailVerificationTokenRepository,
            AccountDeletionRequestRepository accountDeletionRequestRepository,
            OrderRepository orderRepository,
            RestaurantRepository restaurantRepository,
            DeliveryAssignmentRepository deliveryAssignmentRepository,
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            BuyerAddressRepository buyerAddressRepository,
            FcmDeviceTokenRepository fcmDeviceTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            AuthService authService,
            EmailNotificationService emailNotificationService,
            GoogleTokenVerifierService googleTokenVerifierService,
            AuditService auditService
    ) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.buyerProfileRepository = buyerProfileRepository;
        this.sellerProfileRepository = sellerProfileRepository;
        this.deliveryProfileRepository = deliveryProfileRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.emailVerificationTokenRepository = emailVerificationTokenRepository;
        this.accountDeletionRequestRepository = accountDeletionRequestRepository;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.deliveryAssignmentRepository = deliveryAssignmentRepository;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.buyerAddressRepository = buyerAddressRepository;
        this.fcmDeviceTokenRepository = fcmDeviceTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.authService = authService;
        this.emailNotificationService = emailNotificationService;
        this.googleTokenVerifierService = googleTokenVerifierService;
        this.auditService = auditService;
    }

    @Transactional
    public void requestPasswordReset(String rawEmail, String ipAddress) {
        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);
        Optional<User> optUser = userRepository.findByEmail(normalizedEmail);
        if (optUser.isEmpty()) {
            return;
        }
        User user = optUser.get();
        if (user.getDeletedAt() != null
                || (user.getAccountStatus() != null && !AccountStatus.ACTIVE.name().equalsIgnoreCase(user.getAccountStatus()))) {
            return;
        }

        Instant now = Instant.now();
        List<PasswordResetToken> priorUnused = passwordResetTokenRepository.findByUserIdAndUsedAtIsNull(user.getId());
        if (!priorUnused.isEmpty()) {
            for (PasswordResetToken oldToken : priorUnused) {
                oldToken.setUsedAt(now);
            }
            passwordResetTokenRepository.saveAll(priorUnused);
        }

        String rawToken = jwtUtil.generateOpaqueRefreshToken();
        PasswordResetToken resetToken = new PasswordResetToken();
        resetToken.setUserId(user.getId());
        resetToken.setTokenHash(jwtUtil.hashRefreshToken(rawToken));
        resetToken.setCreatedAt(now);
        resetToken.setExpiresAt(now.plusSeconds(RESET_TOKEN_TTL_SECONDS));
        passwordResetTokenRepository.save(resetToken);

        emailNotificationService.sendPasswordResetEmail(user.getEmail(), user.getName(), rawToken);
        auditService.record(user.getId(), user.getRole(), "PASSWORD_RESET_REQUESTED", "USER", user.getId(), null, ipAddress);
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request, String ipAddress) {
        String tokenHash = jwtUtil.hashRefreshToken(request.token().trim());
        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OR_EXPIRED_RESET_TOKEN",
                        "Invalid or expired password reset token"));

        Instant now = Instant.now();
        if (resetToken.getUsedAt() != null || !resetToken.getExpiresAt().isAfter(now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OR_EXPIRED_RESET_TOKEN",
                    "Invalid or expired password reset token");
        }

        User user = userRepository.findById(resetToken.getUserId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        if (user.getDeletedAt() != null
                || (user.getAccountStatus() != null && !AccountStatus.ACTIVE.name().equalsIgnoreCase(user.getAccountStatus()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "Account is not active");
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setUpdatedAt(now);
        userRepository.save(user);

        resetToken.setUsedAt(now);
        passwordResetTokenRepository.save(resetToken);

        revokeAllRefreshTokens(user.getId(), now);
        auditService.record(user.getId(), user.getRole(), "PASSWORD_RESET_COMPLETED", "USER", user.getId(), null, ipAddress);
    }

    @Transactional
    public void verifyEmail(String rawToken, String ipAddress) {
        String tokenHash = jwtUtil.hashRefreshToken(rawToken.trim());
        EmailVerificationToken token = emailVerificationTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OR_EXPIRED_VERIFICATION_TOKEN",
                        "Invalid or expired email verification token"));

        Instant now = Instant.now();
        if (token.getVerifiedAt() != null || !token.getExpiresAt().isAfter(now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OR_EXPIRED_VERIFICATION_TOKEN",
                    "Invalid or expired email verification token");
        }

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        user.setEmailVerified(true);
        user.setUpdatedAt(now);
        userRepository.save(user);

        token.setVerifiedAt(now);
        emailVerificationTokenRepository.save(token);

        auditService.record(user.getId(), user.getRole(), "EMAIL_VERIFIED", "USER", user.getId(), null, ipAddress);
    }

    @Transactional
    public void resendVerification(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        if (Boolean.TRUE.equals(user.getEmailVerified())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMAIL_ALREADY_VERIFIED", "Email address is already verified");
        }

        Instant now = Instant.now();
        Optional<EmailVerificationToken> latest = emailVerificationTokenRepository.findTopByUserIdOrderByCreatedAtDesc(userId);
        if (latest.isPresent() && latest.get().getCreatedAt().plusSeconds(RESEND_COOLDOWN_SECONDS).isAfter(now)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "VERIFICATION_COOLDOWN",
                    "Please wait at least 60 seconds before requesting another verification email");
        }

        authService.issueVerificationToken(user);
    }

    @Transactional
    public AuthResponseDto loginWithGoogle(GoogleAuthRequest request, String ipAddress) {
        GoogleTokenVerifierService.VerifiedGoogleUser googleUser = googleTokenVerifierService.verify(request.idToken());
        RoleType requestedRole = RoleType.fromStringOrNull(request.role());
        if (requestedRole == RoleType.ADMIN) {
            auditService.record(null, "PUBLIC", "BLOCKED_GOOGLE_ADMIN_LOGIN", "USER", googleUser.email(), null, ipAddress);
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_SIGNUP_FORBIDDEN", "Admin accounts cannot use public Google sign-in");
        }

        Optional<User> existingOpt = userRepository.findByEmail(googleUser.email());
        User user;
        if (existingOpt.isPresent()) {
            user = existingOpt.get();
            if (!Boolean.TRUE.equals(user.getEmailVerified())) {
                user.setEmailVerified(true);
                user.setUpdatedAt(Instant.now());
                user = userRepository.save(user);
            }
        } else {
            if (requestedRole == RoleType.SELLER || requestedRole == RoleType.DELIVERY) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "PARTNER_REGISTRATION_REQUIRED",
                        "Partner accounts must complete role registration and admin approval before signing in"
                );
            }
            user = new User();
            user.setName(googleUser.name());
            user.setEmail(googleUser.email());
            user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString() + UUID.randomUUID()));
            user.setProfileImage(googleUser.pictureUrl());
            user.setRole(RoleType.BUYER.legacyName());
            user.setStatus("approved");
            user.setAccountStatus(AccountStatus.ACTIVE.name());
            user.setEmailVerified(true);
            user.setCreatedAt(Instant.now());
            user.setUpdatedAt(Instant.now());
            user = userRepository.save(user);

            UserRole buyerRole = new UserRole();
            buyerRole.setUserId(user.getId());
            buyerRole.setRole(RoleType.BUYER.name());
            buyerRole.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
            buyerRole.setApprovedAt(Instant.now());
            userRoleRepository.save(buyerRole);

            authService.ensureRoleProfile(user.getId(), RoleType.BUYER, request.cityId(), null, null, null, null);
            auditService.record(user.getId(), "BUYER", "GOOGLE_SIGNUP", "USER", user.getId(), null, ipAddress);
        }

        return authService.issueAuthForUser(user, requestedRole, request.deviceInfo());
    }

    @Transactional
    public void deleteAccount(String userId, DeleteAccountRequest request, String ipAddress) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        performAccountDeletion(user, request.password(), request.reason(), ipAddress);
    }

    @Transactional
    public void deleteAccountByCredentials(String rawEmail, String password, String reason, String ipAddress) {
        String normalizedEmail = rawEmail != null ? rawEmail.trim().toLowerCase(Locale.ROOT) : "";
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password"));
        performAccountDeletion(user, password, reason, ipAddress);
    }

    private void performAccountDeletion(User user, String rawPassword, String reason, String ipAddress) {
        if (user.getDeletedAt() != null || AccountStatus.DELETED.name().equalsIgnoreCase(user.getAccountStatus())) {
            throw new ApiException(HttpStatus.GONE, "ACCOUNT_ALREADY_DELETED", "This account has already been deleted");
        }

        List<UserRole> roles = userRoleRepository.findByUserId(user.getId());
        boolean isAdmin = "admin".equalsIgnoreCase(user.getRole())
                || roles.stream().anyMatch(r -> "ADMIN".equalsIgnoreCase(r.getRole()));
        if (isAdmin) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_SELF_DELETE_FORBIDDEN", "Admin accounts cannot be self-deleted");
        }

        if (rawPassword == null || !passwordEncoder.matches(rawPassword, user.getPassword())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Incorrect password");
        }

        if (hasActiveOrdersOrAssignments(user.getId())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ACTIVE_ORDERS_EXIST",
                    "Cannot delete account while you have active in-progress orders. Complete or cancel them first."
            );
        }

        Instant now = Instant.now();
        String userId = user.getId();

        revokeAllRefreshTokens(userId, now);
        fcmDeviceTokenRepository.deleteByUserId(userId);
        cartItemRepository.deleteByUserId(userId);
        cartRepository.findByUserId(userId).ifPresent(cartRepository::delete);
        buyerAddressRepository.deleteAll(buyerAddressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(userId));
        buyerProfileRepository.findById(userId).ifPresent(buyerProfileRepository::delete);

        sellerProfileRepository.findById(userId).ifPresent(sp -> {
            sp.setBusinessName("Deleted Merchant");
            sp.setGstNumber(null);
            sp.setPanNumber(null);
            sp.setBankAccountMasked(null);
            sp.setIfscCode(null);
            sp.setRazorpayLinkedAccountId(null);
            sellerProfileRepository.save(sp);
        });

        deliveryProfileRepository.findById(userId).ifPresent(dp -> {
            dp.setIsOnline(false);
            dp.setVehicleNumber(null);
            dp.setLicenseNumber(null);
            dp.setCurrentLat(null);
            dp.setCurrentLng(null);
            dp.setRazorpayxFundAccountId(null);
            deliveryProfileRepository.save(dp);
        });

        List<Restaurant> ownedRestaurants = restaurantRepository.findByOwnerUserIdOrderByCreatedAtDesc(userId);
        if (!ownedRestaurants.isEmpty()) {
            for (Restaurant restaurant : ownedRestaurants) {
                restaurant.setIsOnline(false);
                restaurant.setPhone(null);
            }
            restaurantRepository.saveAll(ownedRestaurants);
        }

        user.setName("Deleted User");
        user.setEmail("deleted-" + UUID.randomUUID() + "@deleted.oraclesplate.invalid");
        user.setPhone(null);
        user.setProfileImage(null);
        user.setAccountStatus(AccountStatus.DELETED.name());
        user.setStatus("deleted");
        user.setEmailVerified(false);
        user.setDeletedAt(now);
        user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString() + UUID.randomUUID()));
        user.setUpdatedAt(now);
        userRepository.save(user);

        AccountDeletionRequest deletionRecord = new AccountDeletionRequest();
        deletionRecord.setUserId(userId);
        deletionRecord.setReason(trimToMax(reason, 500));
        deletionRecord.setStatus("COMPLETED");
        deletionRecord.setRequestedAt(now);
        deletionRecord.setCompletedAt(now);
        accountDeletionRequestRepository.save(deletionRecord);

        auditService.record(userId, "USER", "ACCOUNT_DELETED", "USER", userId, null, ipAddress);
    }

    private boolean hasActiveOrdersOrAssignments(String userId) {
        if (hasAnyActiveOrder(orderRepository.findByUserId(userId))) {
            return true;
        }
        if (hasAnyActiveOrder(orderRepository.findByDeliveryPersonId(userId))) {
            return true;
        }
        if (!deliveryAssignmentRepository.findByDeliveryPartnerIdAndStatusInOrderByOfferedAtDesc(
                userId, List.of("OFFERED", "ACCEPTED")
        ).isEmpty()) {
            return true;
        }
        List<Restaurant> restaurants = restaurantRepository.findByOwnerUserIdOrderByCreatedAtDesc(userId);
        if (!restaurants.isEmpty()) {
            List<String> restaurantIds = restaurants.stream().map(Restaurant::getId).toList();
            if (hasAnyActiveOrder(orderRepository.findByRestaurantIdInOrderByPlacedAtDescTimestampDesc(restaurantIds))) {
                return true;
            }
        }
        return hasAnyActiveOrder(orderRepository.findByItemsSellerId(userId));
    }

    private boolean hasAnyActiveOrder(List<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return false;
        }
        for (Order order : orders) {
            String status = order.getStatus() == null ? "" : order.getStatus().trim().toUpperCase(Locale.ROOT);
            if (ACTIVE_ORDER_STATUSES.contains(status)) {
                return true;
            }
        }
        return false;
    }

    private void revokeAllRefreshTokens(String userId, Instant now) {
        List<RefreshToken> active = refreshTokenRepository.findByUserIdAndRevokedAtIsNull(userId);
        if (!active.isEmpty()) {
            for (RefreshToken token : active) {
                token.setRevokedAt(now);
            }
            refreshTokenRepository.saveAll(active);
        }
    }

    private static String trimToMax(String input, int maxLen) {
        if (input == null) {
            return null;
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
