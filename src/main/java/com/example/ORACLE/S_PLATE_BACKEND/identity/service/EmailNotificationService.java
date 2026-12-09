package com.example.ORACLE.S_PLATE_BACKEND.identity.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Service
public class EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final boolean mailEnabled;
    private final String fromAddress;
    private final String publicBaseUrl;

    public EmailNotificationService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${app.mail.enabled:false}") boolean mailEnabled,
            @Value("${app.mail.from:no-reply@oraclesplate.com}") String fromAddress,
            @Value("${app.public-base-url:http://localhost:8080}") String publicBaseUrl
    ) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
        this.publicBaseUrl = publicBaseUrl;
    }

    public boolean sendPasswordResetEmail(String toEmail, String userName, String rawToken) {
        String encodedToken = URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        String resetUrl = stripTrailingSlash(publicBaseUrl) + "/reset-password?token=" + encodedToken;
        String subject = "The Oracle's Plate — Password Reset Instructions";
        String body = """
                Hello %s,

                We received a request to reset the password for your The Oracle's Plate account.

                Reset token: %s
                Reset link: %s

                This token expires in 15 minutes and can only be used once.
                If you did not request a password reset, please ignore this email.
                """.formatted(safeName(userName), rawToken, resetUrl);
        return dispatchEmail(toEmail, subject, body, "password_reset");
    }

    public boolean sendEmailVerificationEmail(String toEmail, String userName, String rawToken) {
        String encodedToken = URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        String verifyUrl = stripTrailingSlash(publicBaseUrl) + "/verify-email?token=" + encodedToken;
        String subject = "The Oracle's Plate — Verify Your Email Address";
        String body = """
                Hello %s,

                Welcome to The Oracle's Plate! Please verify your email address using the token or link below:

                Verification token: %s
                Verification link: %s

                This token expires in 24 hours.
                """.formatted(safeName(userName), rawToken, verifyUrl);
        return dispatchEmail(toEmail, subject, body, "email_verification");
    }

    private boolean dispatchEmail(String toEmail, String subject, String body, String purpose) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (!mailEnabled || sender == null) {
            log.info("SMTP email dispatch skipped (mailEnabled={}, senderAvailable={}, purpose={}, target={})",
                    mailEnabled, sender != null, purpose, maskEmail(toEmail));
            return false;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject(subject);
            message.setText(body);
            sender.send(message);
            log.info("Email dispatched (purpose={}, target={})", purpose, maskEmail(toEmail));
            return true;
        } catch (Exception ex) {
            log.warn("Failed to dispatch email (purpose={}, target={}): {}", purpose, maskEmail(toEmail), ex.getMessage());
            return false;
        }
    }

    private static String safeName(String name) {
        return (name == null || name.isBlank()) ? "Customer" : name.trim();
    }

    private static String stripTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return "http://localhost:8080";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "***";
        }
        int at = email.indexOf('@');
        if (at <= 1) {
            return "***" + email.substring(at);
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
