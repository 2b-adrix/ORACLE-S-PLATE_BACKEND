package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.buyer.BuyerAddress;
import com.example.ORACLE.S_PLATE_BACKEND.buyer.BuyerAddressRepository;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.*;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceToken;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceTokenRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.security.JwtUtil;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class Phase6AuthLifecycleIntegrationTest {

    private static HttpServer googleMockServer;
    private static String googleTokenInfoUrl;

    static {
        try {
            googleMockServer = HttpServer.create(new InetSocketAddress(0), 0);
            googleMockServer.createContext("/tokeninfo", exchange -> {
                String query = exchange.getRequestURI().getRawQuery();
                byte[] responseBytes;
                int status;
                if (query != null && query.contains("valid-google-token")) {
                    long exp = Instant.now().plusSeconds(3600).getEpochSecond();
                    String json = """
                            {
                              "iss": "https://accounts.google.com",
                              "aud": "test-google-client-id",
                              "sub": "google-sub-123",
                              "email": "google.buyer@example.com",
                              "email_verified": "true",
                              "name": "Google Buyer",
                              "exp": "%d"
                            }
                            """.formatted(exp);
                    responseBytes = json.getBytes(StandardCharsets.UTF_8);
                    status = 200;
                } else if (query != null && query.contains("wrong-aud-token")) {
                    long exp = Instant.now().plusSeconds(3600).getEpochSecond();
                    String json = """
                            {
                              "iss": "https://accounts.google.com",
                              "aud": "wrong-client-id",
                              "sub": "google-sub-999",
                              "email": "wrong.aud@example.com",
                              "email_verified": "true",
                              "exp": "%d"
                            }
                            """.formatted(exp);
                    responseBytes = json.getBytes(StandardCharsets.UTF_8);
                    status = 200;
                } else {
                    responseBytes = "{\"error_description\":\"Invalid Value\"}".getBytes(StandardCharsets.UTF_8);
                    status = 400;
                }
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, responseBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(responseBytes);
                }
            });
            googleMockServer.start();
            googleTokenInfoUrl = "http://localhost:" + googleMockServer.getAddress().getPort() + "/tokeninfo";
        } catch (IOException e) {
            throw new RuntimeException("Failed to start mock Google tokeninfo server", e);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("app.auth.google-client-ids", () -> "test-google-client-id");
        registry.add("app.auth.google-tokeninfo-url", () -> googleTokenInfoUrl);
    }

    @AfterAll
    static void stopMockServer() {
        if (googleMockServer != null) {
            googleMockServer.stop(0);
        }
    }

    @Autowired private WebApplicationContext context;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private PasswordResetTokenRepository passwordResetTokenRepository;
    @Autowired private EmailVerificationTokenRepository emailVerificationTokenRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private AccountDeletionRequestRepository accountDeletionRequestRepository;
    @Autowired private BuyerAddressRepository buyerAddressRepository;
    @Autowired private FcmDeviceTokenRepository fcmDeviceTokenRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void forgotAndResetPasswordRevokesRefreshTokensAndSingleUseEnforced() throws Exception {
        String email = "reset-" + UUID.randomUUID() + "@example.com";
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Reset Buyer",
                                  "email": "%s",
                                  "password": "OldPassword123",
                                  "role": "BUYER"
                                }
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode regJson = objectMapper.readTree(reg.getResponse().getContentAsString());
        String userId = regJson.get("uid").asText();
        String refreshToken = regJson.get("refreshToken").asText();

        // Unknown email also returns 200 generic response (no enumeration)
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody-" + UUID.randomUUID() + "@example.com\"}"))
                .andExpect(status().isOk());

        // Known email creates hashed reset token without exposing raw token
        MvcResult forgotRes = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        assertFalse(forgotRes.getResponse().getContentAsString().contains("token"));

        List<PasswordResetToken> activeTokens = passwordResetTokenRepository.findByUserIdAndUsedAtIsNull(userId);
        assertEquals(1, activeTokens.size());

        // Replace stored token hash with a known raw token to simulate email delivery
        String rawResetToken = "known-reset-token-" + UUID.randomUUID();
        PasswordResetToken tokenEntity = activeTokens.get(0);
        tokenEntity.setTokenHash(jwtUtil.hashRefreshToken(rawResetToken));
        passwordResetTokenRepository.save(tokenEntity);

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "token": "%s",
                                  "newPassword": "NewPassword456"
                                }
                                """.formatted(rawResetToken)))
                .andExpect(status().isOk());

        // Reusing reset token fails
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "token": "%s",
                                  "newPassword": "AnotherPassword789"
                                }
                                """.formatted(rawResetToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_OR_EXPIRED_RESET_TOKEN"));

        // Old refresh token was revoked
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("TOKEN_REUSE_DETECTED"));

        // Old password fails, new password succeeds
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"OldPassword123\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"NewPassword456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void emailVerificationCooldownAndVerificationFlow() throws Exception {
        String email = "verify-" + UUID.randomUUID() + "@example.com";
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Verify Buyer",
                                  "email": "%s",
                                  "password": "Password123",
                                  "role": "BUYER"
                                }
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.emailVerified").value(false))
                .andReturn();
        JsonNode regJson = objectMapper.readTree(reg.getResponse().getContentAsString());
        String accessToken = regJson.get("accessToken").asText();
        String userId = regJson.get("uid").asText();

        // Immediate resend triggers 60s cooldown
        mockMvc.perform(post("/api/v1/auth/resend-verification")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("VERIFICATION_COOLDOWN"));

        EmailVerificationToken evToken = emailVerificationTokenRepository.findTopByUserIdOrderByCreatedAtDesc(userId)
                .orElseThrow();
        String rawVerifyToken = "known-verify-token-" + UUID.randomUUID();
        evToken.setTokenHash(jwtUtil.hashRefreshToken(rawVerifyToken));
        emailVerificationTokenRepository.save(evToken);

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawVerifyToken + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void googleLoginVerifiesTokenAuthoritatively() throws Exception {
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"valid-google-token\",\"role\":\"BUYER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.email").value("google.buyer@example.com"))
                .andExpect(jsonPath("$.user.emailVerified").value(true));

        // Wrong audience rejected
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"wrong-aud-token\",\"role\":\"BUYER\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("GOOGLE_CLIENT_MISMATCH"));

        // Admin self-login rejected
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"valid-google-token\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ADMIN_SIGNUP_FORBIDDEN"));
    }

    @Test
    void accountDeletionBlockedByActiveOrdersAndAnonymizesPiiAfterCompletion() throws Exception {
        String email = "delete-" + UUID.randomUUID() + "@example.com";
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Delete Me",
                                  "email": "%s",
                                  "password": "Password123",
                                  "phone": "+919876543210",
                                  "role": "BUYER"
                                }
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode regJson = objectMapper.readTree(reg.getResponse().getContentAsString());
        String accessToken = regJson.get("accessToken").asText();
        String userId = regJson.get("uid").asText();

        BuyerAddress addr = new BuyerAddress();
        addr.setUserId(userId);
        addr.setLabel("Home");
        addr.setAddressLine("123 Main Street");
        buyerAddressRepository.save(addr);

        FcmDeviceToken fcm = new FcmDeviceToken();
        fcm.setUserId(userId);
        fcm.setToken("fcm-token-" + UUID.randomUUID());
        fcm.setAppFlavor("buyer");
        fcmDeviceTokenRepository.save(fcm);

        Order order = new Order();
        order.setUserId(userId);
        order.setUserName("Delete Me");
        order.setTotalAmount(250.0);
        order.setAddress("123 Main Street");
        order.setPaymentMethod("COD");
        order.setStatus("PLACED");
        order.setTimestamp(System.currentTimeMillis());
        order = orderRepository.save(order);

        // Wrong password fails
        mockMvc.perform(post("/api/v1/account/delete")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"WrongPass\"}"))
                .andExpect(status().isUnauthorized());

        // Active order blocks deletion
        mockMvc.perform(post("/api/v1/account/delete")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Password123\",\"reason\":\"Testing\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ACTIVE_ORDERS_EXIST"));

        // Mark order delivered and retry deletion
        order.setStatus("DELIVERED");
        orderRepository.save(order);

        mockMvc.perform(post("/api/v1/account/delete")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Password123\",\"reason\":\"No longer needed\"}"))
                .andExpect(status().isOk());

        User deletedUser = userRepository.findById(userId).orElseThrow();
        assertEquals("Deleted User", deletedUser.getName());
        assertTrue(deletedUser.getEmail().endsWith("@deleted.oraclesplate.invalid"));
        assertNull(deletedUser.getPhone());
        assertEquals(AccountStatus.DELETED.name(), deletedUser.getAccountStatus());
        assertNotNull(deletedUser.getDeletedAt());
        assertTrue(buyerAddressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(userId).isEmpty());
        assertTrue(fcmDeviceTokenRepository.findByUserId(userId).isEmpty());
        assertTrue(refreshTokenRepository.findByUserIdAndRevokedAtIsNull(userId).isEmpty());
        assertEquals(1, accountDeletionRequestRepository.findByUserIdOrderByRequestedAtDesc(userId).size());

        // Historical order is preserved for accounting/legal compliance
        assertTrue(orderRepository.findById(order.getId()).isPresent());

        // Deleted user cannot log in again with old email or anonymized email
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + deletedUser.getEmail() + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicDeletionAndLegalPagesRenderAndProcessForm() throws Exception {
        mockMvc.perform(get("/account-deletion"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Delete Your Account")));

        mockMvc.perform(get("/legal/privacy-policy"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Privacy Policy")));

        mockMvc.perform(get("/legal/terms"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Terms")));

        String email = "webdel-" + UUID.randomUUID() + "@example.com";
        User user = new User();
        user.setName("Web Delete User");
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("WebPass123"));
        user.setRole("buyer");
        user.setStatus("approved");
        user.setAccountStatus(AccountStatus.ACTIVE.name());
        user.setEmailVerified(true);
        user = userRepository.save(user);

        UserRole role = new UserRole();
        role.setUserId(user.getId());
        role.setRole("BUYER");
        role.setApprovalStatus("APPROVED");
        userRoleRepository.save(role);

        mockMvc.perform(post("/account-deletion")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", "WebPass123")
                        .param("reason", "Web portal test"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("permanently deleted")));

        User updated = userRepository.findById(user.getId()).orElseThrow();
        assertEquals(AccountStatus.DELETED.name(), updated.getAccountStatus());
    }
}
