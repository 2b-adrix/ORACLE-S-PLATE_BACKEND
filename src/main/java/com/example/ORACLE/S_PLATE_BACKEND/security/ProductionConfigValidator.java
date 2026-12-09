package com.example.ORACLE.S_PLATE_BACKEND.security;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Component
@Profile("prod")
public class ProductionConfigValidator {

    private static final Logger log = LoggerFactory.getLogger(ProductionConfigValidator.class);

    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    @Value("${jwt.secret:}")
    private String jwtSecret;

    @Value("${app.cors.allowed-origins:}")
    private String corsAllowedOrigins;

    @Value("${app.media.provider:local}")
    private String mediaProvider;

    @Value("${app.media.supabase.url:}")
    private String supabaseUrl;

    @Value("${app.media.supabase.service-role-key:}")
    private String supabaseServiceRoleKey;

    @Value("${app.media.cloudinary.cloud-name:}")
    private String cloudinaryCloudName;

    @Value("${app.media.cloudinary.api-key:}")
    private String cloudinaryApiKey;

    @Value("${app.media.cloudinary.api-secret:}")
    private String cloudinaryApiSecret;

    @Value("${razorpay.key-id:}")
    private String razorpayKeyId;

    @Value("${razorpay.key-secret:}")
    private String razorpayKeySecret;

    @Value("${app.fcm.service-account-path:}")
    private String fcmPath;

    @Value("${app.fcm.service-account-json:}")
    private String fcmJson;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    @PostConstruct
    public void validateProductionConfig() {
        if (datasourceUrl == null || datasourceUrl.isBlank()) {
            throw new IllegalStateException("SPRING_DATASOURCE_URL must be set in prod profile");
        }
        if (datasourceUrl.toLowerCase(Locale.ROOT).contains("jdbc:h2:")) {
            throw new IllegalStateException("Embedded H2 datasource is forbidden in prod profile");
        }
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes in prod profile");
        }

        List<String> origins = Arrays.stream((corsAllowedOrigins == null ? "" : corsAllowedOrigins).split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (origins.isEmpty() || origins.stream().anyMatch("*"::equals)) {
            throw new IllegalStateException("CORS_ALLOWED_ORIGINS must specify explicit origins (wildcard '*' is forbidden) in prod profile");
        }

        String provider = mediaProvider == null ? "" : mediaProvider.trim().toLowerCase(Locale.ROOT);
        if ("local".equals(provider) || provider.isBlank()) {
            throw new IllegalStateException("APP_MEDIA_PROVIDER=local is forbidden in prod profile; use 'supabase' or 'cloudinary'");
        }
        if ("supabase".equals(provider)) {
            if (isBlank(supabaseUrl) || isBlank(supabaseServiceRoleKey)) {
                throw new IllegalStateException("APP_MEDIA_SUPABASE_URL and APP_MEDIA_SUPABASE_SERVICE_ROLE_KEY are required when APP_MEDIA_PROVIDER=supabase");
            }
        } else if ("cloudinary".equals(provider)) {
            if (isBlank(cloudinaryCloudName) || isBlank(cloudinaryApiKey) || isBlank(cloudinaryApiSecret)) {
                throw new IllegalStateException("Cloudinary credentials are required when APP_MEDIA_PROVIDER=cloudinary");
            }
        }

        if (isBlank(razorpayKeyId) || isBlank(razorpayKeySecret)) {
            log.warn("Razorpay keys are not set in prod profile; online Razorpay checkout will return 503 RAZORPAY_NOT_CONFIGURED");
        }
        if (isBlank(fcmJson) && isBlank(fcmPath)) {
            log.warn("FCM HTTP v1 service account is not configured in prod profile; push notifications will remain inactive");
        }
        if (!mailEnabled) {
            log.warn("Transactional SMTP email (APP_MAIL_ENABLED=false) is disabled in prod profile");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
