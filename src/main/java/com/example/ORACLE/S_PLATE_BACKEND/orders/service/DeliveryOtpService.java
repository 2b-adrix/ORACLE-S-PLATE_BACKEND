package com.example.ORACLE.S_PLATE_BACKEND.orders.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class DeliveryOtpService {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final long DEFAULT_EXPIRY_HOURS = 24L;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern SIX_DIGIT_OTP = Pattern.compile("^\\d{6}$");

    private final PasswordEncoder passwordEncoder;

    public DeliveryOtpService(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    public String generateOtp() {
        return String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    public String hashOtp(String rawOtp) {
        if (rawOtp == null || !SIX_DIGIT_OTP.matcher(rawOtp.trim()).matches()) {
            throw new IllegalArgumentException("OTP must be a 6-digit numeric code");
        }
        return passwordEncoder.encode(rawOtp.trim());
    }

    public void verifyOtpOrThrow(Order order, String submittedOtp) {
        if (submittedOtp == null || submittedOtp.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "DELIVERY_OTP_REQUIRED",
                    "Delivery OTP from the customer is required to complete delivery"
            );
        }

        String storedOtpHash = order.getDeliveryOtpHash();
        if (storedOtpHash == null || storedOtpHash.isBlank()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DELIVERY_OTP_NOT_GENERATED",
                    "Delivery OTP has not been initialized for this order"
            );
        }

        int failedAttempts = order.getDeliveryOtpFailedAttempts() != null ? order.getDeliveryOtpFailedAttempts() : 0;
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "DELIVERY_OTP_MAX_ATTEMPTS_EXCEEDED",
                    "Maximum OTP verification attempts exceeded. Customer must regenerate a new OTP."
            );
        }

        Instant createdAt = order.getDeliveryOtpCreatedAt();
        if (createdAt != null && Instant.now().isAfter(createdAt.plus(DEFAULT_EXPIRY_HOURS, ChronoUnit.HOURS))) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "DELIVERY_OTP_EXPIRED",
                    "Delivery OTP has expired. Customer must regenerate a new OTP."
            );
        }

        String normalized = submittedOtp.trim();
        if (!SIX_DIGIT_OTP.matcher(normalized).matches() || !passwordEncoder.matches(normalized, storedOtpHash)) {
            int newAttemptCount = failedAttempts + 1;
            order.setDeliveryOtpFailedAttempts(newAttemptCount);
            if (newAttemptCount >= MAX_FAILED_ATTEMPTS) {
                throw new ApiException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "DELIVERY_OTP_MAX_ATTEMPTS_EXCEEDED",
                        "Maximum OTP verification attempts exceeded. Customer must regenerate a new OTP."
                );
            }
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DELIVERY_OTP",
                    "Incorrect delivery OTP. Attempt " + newAttemptCount + " of " + MAX_FAILED_ATTEMPTS + "."
            );
        }
    }

    public void verifyOtpOrThrow(String submittedOtp, String storedOtpHash) {
        if (submittedOtp == null || submittedOtp.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "DELIVERY_OTP_REQUIRED",
                    "Delivery OTP from the customer is required to complete delivery"
            );
        }
        if (storedOtpHash == null || storedOtpHash.isBlank()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DELIVERY_OTP_NOT_GENERATED",
                    "Delivery OTP has not been initialized for this order"
            );
        }
        String normalized = submittedOtp.trim();
        if (!SIX_DIGIT_OTP.matcher(normalized).matches() || !passwordEncoder.matches(normalized, storedOtpHash)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DELIVERY_OTP",
                    "Incorrect delivery OTP"
            );
        }
    }
}
