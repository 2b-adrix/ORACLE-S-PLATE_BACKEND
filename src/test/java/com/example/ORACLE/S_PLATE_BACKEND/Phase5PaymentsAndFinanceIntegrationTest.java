package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.AccountStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.payments.service.RazorpaySignatureVerifier;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class Phase5PaymentsAndFinanceIntegrationTest {

    private static final String TEST_KEY_ID = "rzp_test_oracles123";
    private static final String TEST_KEY_SECRET = "test_secret_key_for_hmac_verification";
    private static final String TEST_WEBHOOK_SECRET = "test_webhook_secret_hmac";

    private static HttpServer mockRazorpayServer;
    private static final java.util.concurrent.atomic.AtomicInteger MOCK_ORDER_SEQ = new java.util.concurrent.atomic.AtomicInteger(0);

    @Autowired private WebApplicationContext context;
    @Autowired private UserRepository userRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RazorpaySignatureVerifier signatureVerifier;

    private MockMvc mockMvc;

    @BeforeAll
    static void startMockGateway() throws Exception {
        MOCK_ORDER_SEQ.set(0);
        mockRazorpayServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        mockRazorpayServer.createContext("/orders", exchange -> {
            String orderId = "order_rzp_test_" + MOCK_ORDER_SEQ.incrementAndGet();
            byte[] resp = """
                    {"id":"%s","entity":"order","status":"created"}
                    """.formatted(orderId).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        mockRazorpayServer.createContext("/payments/", exchange -> {
            byte[] resp = """
                    {"id":"rfnd_rzp_test_001","entity":"refund","status":"processed"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        mockRazorpayServer.start();
    }

    @AfterAll
    static void stopMockGateway() {
        if (mockRazorpayServer != null) {
            mockRazorpayServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerRazorpayProps(DynamicPropertyRegistry registry) {
        registry.add("razorpay.key-id", () -> TEST_KEY_ID);
        registry.add("razorpay.key-secret", () -> TEST_KEY_SECRET);
        registry.add("razorpay.webhook-secret", () -> TEST_WEBHOOK_SECRET);
        registry.add("razorpay.api-base-url",
                () -> "http://localhost:" + mockRazorpayServer.getAddress().getPort());
    }

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void razorpayVerificationWebhookRefundAndFinanceSettlementLifecycle() throws Exception {
        String adminToken = seedAdminAndLogin("p5-admin-" + UUID.randomUUID() + "@test.com");

        // Register & approve Seller
        String sellerEmail = "p5-seller-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase5 Seller","email":"%s","password":"Password123!","role":"SELLER","businessName":"Phase5 Kitchen"}
                                """.formatted(sellerEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String sellerId = objectMapper.readTree(sellerReg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/users/" + sellerId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        String sellerToken = loginAndGetAccessToken(sellerEmail, "Password123!", "seller");

        // Create & approve Restaurant + Food
        MvcResult restRes = mockMvc.perform(post("/api/v1/seller/restaurants")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Chittor Feast","cityId":"city-udaipur","address":"10 Lake View","lat":24.5854,"lng":73.7125}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String restaurantId = objectMapper.readTree(restRes.getResponse().getContentAsString()).path("id").asText();
        mockMvc.perform(post("/api/v1/admin/restaurants/" + restaurantId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/seller/restaurants/" + restaurantId + "/online")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isOnline\":true}"))
                .andExpect(status().isOk());

        MvcResult foodRes = mockMvc.perform(post("/api/v1/seller/restaurants/" + restaurantId + "/menu")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Rajasthani Thali","description":"Royal meal","price":200.0,"category":"Thali","isVeg":true,"isAvailable":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String foodId = objectMapper.readTree(foodRes.getResponse().getContentAsString()).path("id").asText();

        // Register & approve Driver
        String driverEmail = "p5-driver-" + UUID.randomUUID() + "@test.com";
        MvcResult driverReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase5 Driver","email":"%s","password":"Password123!","role":"DELIVERY","cityId":"city-udaipur","vehicleType":"Bike"}
                                """.formatted(driverEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String driverId = objectMapper.readTree(driverReg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/delivery-partners/" + driverId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        String driverToken = loginAndGetAccessToken(driverEmail, "Password123!", "delivery");
        mockMvc.perform(patch("/api/v1/delivery/status")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isOnline":true,"lat":24.5860,"lng":73.7130,"cityId":"city-udaipur"}
                                """))
                .andExpect(status().isOk());

        // Register Buyer & check payment config
        String buyerEmail = "p5-buyer-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase5 Buyer","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(buyerEmail)))
                .andExpect(status().isOk());
        String buyerToken = loginAndGetAccessToken(buyerEmail, "Password123!", "buyer");

        mockMvc.perform(get("/api/v1/payments/config")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onlinePaymentsEnabled").value(true))
                .andExpect(jsonPath("$.keyId").value(TEST_KEY_ID))
                .andExpect(jsonPath("$.mode").value("TEST"));

        // Buyer adds address, adds to cart, places RAZORPAY order
        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"city-udaipur","label":"Home","addressLine":"55 Palace Road","lat":24.5900,"lng":73.7200,"isDefault":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String addressId = objectMapper.readTree(addrRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"foodItemId":"%s","quantity":2,"replaceCart":false}
                                """.formatted(foodId)))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerToken)
                        .header("Idempotency-Key", "p5-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":"%s","paymentMethod":"RAZORPAY"}
                                """.formatted(addressId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"))
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String deliveryOtp = orderJson.path("deliveryOtp").asText();
        assertTrue(deliveryOtp.matches("\\d{6}"));

        // Create Razorpay gateway order
        MvcResult gwOrderRes = mockMvc.perform(post("/api/v1/payments/razorpay/order")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s"}
                                """.formatted(orderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gatewayOrderId").isNotEmpty())
                .andReturn();
        String gatewayOrderId = objectMapper.readTree(gwOrderRes.getResponse().getContentAsString()).path("gatewayOrderId").asText();

        // Tampered signature must fail with 401
        mockMvc.perform(post("/api/v1/payments/razorpay/verify")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","razorpayOrderId":"%s","razorpayPaymentId":"pay_rzp_001","razorpaySignature":"bad_sig"}
                                """.formatted(orderId, gatewayOrderId)))
                .andExpect(status().isUnauthorized());

        // Valid HMAC signature must succeed and mark order PAID
        String paymentId = "pay_rzp_test_001";
        String validSignature = signatureVerifier.hmacSha256Hex(gatewayOrderId + "|" + paymentId, TEST_KEY_SECRET);
        mockMvc.perform(post("/api/v1/payments/razorpay/verify")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","razorpayOrderId":"%s","razorpayPaymentId":"%s","razorpaySignature":"%s"}
                                """.formatted(orderId, gatewayOrderId, paymentId, validSignature)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CAPTURED"));

        // Webhook with invalid signature -> 401; valid signature + idempotent replay -> 200
        String webhookBody = """
                {"event":"payment.captured","payload":{"payment":{"entity":{"id":"%s","order_id":"%s"}}}}
                """.formatted(paymentId, gatewayOrderId).trim();
        String webhookSig = signatureVerifier.hmacSha256Hex(webhookBody, TEST_WEBHOOK_SECRET);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", "forged")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookBody))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", webhookSig)
                        .header("X-Razorpay-Event-Id", "evt_unique_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookBody))
                .andExpect(status().isOk());

        // Duplicate webhook event must also succeed idempotently
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", webhookSig)
                        .header("X-Razorpay-Event-Id", "evt_unique_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookBody))
                .andExpect(status().isOk());

        // Complete order lifecycle so ledger splits seller + commission + driver
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":15}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/preparing")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk());

        MvcResult offersRes = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driverToken))
                .andExpect(status().isOk())
                .andReturn();
        String assignmentId = objectMapper.readTree(offersRes.getResponse().getContentAsString()).get(0).path("id").asText();

        mockMvc.perform(post("/api/v1/delivery/assignments/" + assignmentId + "/accept")
                        .header("Authorization", "Bearer " + driverToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/pickup")
                        .header("Authorization", "Bearer " + driverToken))
                .andExpect(status().isOk());
        // Prepaid delivery must reject missing OTP before accepting valid OTP
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_REQUIRED"));

        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"otp":"%s"}
                                """.formatted(deliveryOtp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));

        // Verify immutable ledger entries and finance summary
        MvcResult summaryRes = mockMvc.perform(get("/api/v1/admin/finance/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode summary = objectMapper.readTree(summaryRes.getResponse().getContentAsString());
        assertTrue(summary.path("deliveredOrdersCount").asLong() >= 1);
        assertTrue(summary.path("grossRevenue").asDouble() > 0);
        assertTrue(summary.path("platformCommission").asDouble() > 0);
        assertTrue(summary.path("sellerNetEarned").asDouble() > 0);
        assertTrue(summary.path("deliveryGrossEarned").asDouble() > 0);

        // Generate seller settlements & mark settled (plus verify idempotency on second generate)
        MvcResult genSetRes = mockMvc.perform(post("/api/v1/admin/finance/settlements/generate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode settlements = objectMapper.readTree(genSetRes.getResponse().getContentAsString());
        String settlementId = null;
        for (JsonNode s : settlements) {
            if (restaurantId.equals(s.path("restaurantId").asText())) {
                settlementId = s.path("id").asText();
                break;
            }
        }
        assertNotNull(settlementId, "Settlement should be generated for restaurant " + restaurantId);

        mockMvc.perform(post("/api/v1/admin/finance/settlements/generate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(post("/api/v1/admin/finance/settlements/" + settlementId + "/settle")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayReferenceId\":\"TRF-TEST-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SETTLED"));

        // Seller finance summary reflects settled balance
        mockMvc.perform(get("/api/v1/seller/finance/summary")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sellerPendingSettlement").value(0.0));

        // Generate delivery payouts & mark paid
        MvcResult genPayRes = mockMvc.perform(post("/api/v1/admin/finance/payouts/generate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode payouts = objectMapper.readTree(genPayRes.getResponse().getContentAsString());
        String payoutId = null;
        for (JsonNode p : payouts) {
            if (driverId.equals(p.path("deliveryUserId").asText())) {
                payoutId = p.path("id").asText();
                break;
            }
        }
        assertNotNull(payoutId, "Payout should be generated for driver " + driverId);

        mockMvc.perform(post("/api/v1/admin/finance/payouts/" + payoutId + "/pay")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));

        // Admin initiates partial refund & prevents over-refund
        mockMvc.perform(post("/api/v1/payments/refunds")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","amount":50.00,"reason":"Missing dessert"}
                                """.formatted(orderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSED"));

        mockMvc.perform(post("/api/v1/payments/refunds")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","amount":9999.00,"reason":"Over refund"}
                                """.formatted(orderId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void failedPaymentWebhookDoesNotCreditLedgerAndMarksOrderFailed() throws Exception {
        String adminToken = seedAdminAndLogin("p5f-admin-" + UUID.randomUUID() + "@test.com");

        String sellerEmail = "p5f-seller-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase5F Seller","email":"%s","password":"Password123!","role":"SELLER","businessName":"Phase5F Kitchen"}
                                """.formatted(sellerEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String sellerId = objectMapper.readTree(sellerReg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/users/" + sellerId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        String sellerToken = loginAndGetAccessToken(sellerEmail, "Password123!", "seller");

        MvcResult restRes = mockMvc.perform(post("/api/v1/seller/restaurants")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"FailedPay Kitchen","cityId":"city-udaipur","address":"12 Lake View","lat":24.5854,"lng":73.7125}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String restaurantId = objectMapper.readTree(restRes.getResponse().getContentAsString()).path("id").asText();
        mockMvc.perform(post("/api/v1/admin/restaurants/" + restaurantId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/seller/restaurants/" + restaurantId + "/online")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isOnline\":true}"))
                .andExpect(status().isOk());

        MvcResult foodRes = mockMvc.perform(post("/api/v1/seller/restaurants/" + restaurantId + "/menu")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Dal Baati","description":"Traditional","price":150.0,"category":"Thali","isVeg":true,"isAvailable":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String foodId = objectMapper.readTree(foodRes.getResponse().getContentAsString()).path("id").asText();

        String buyerEmail = "p5f-buyer-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase5F Buyer","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(buyerEmail)))
                .andExpect(status().isOk());
        String buyerToken = loginAndGetAccessToken(buyerEmail, "Password123!", "buyer");

        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"city-udaipur","label":"Home","addressLine":"88 City Palace","lat":24.5900,"lng":73.7200,"isDefault":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String addressId = objectMapper.readTree(addrRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"foodItemId":"%s","quantity":1,"replaceCart":false}
                                """.formatted(foodId)))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerToken)
                        .header("Idempotency-Key", "p5f-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":"%s","paymentMethod":"RAZORPAY"}
                                """.formatted(addressId)))
                .andExpect(status().isCreated())
                .andReturn();
        String orderId = objectMapper.readTree(orderRes.getResponse().getContentAsString()).path("id").asText();

        MvcResult gwOrderRes = mockMvc.perform(post("/api/v1/payments/razorpay/order")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s"}
                                """.formatted(orderId)))
                .andExpect(status().isOk())
                .andReturn();
        String gatewayOrderId = objectMapper.readTree(gwOrderRes.getResponse().getContentAsString()).path("gatewayOrderId").asText();

        String failBody = """
                {"event":"payment.failed","payload":{"payment":{"entity":{"id":"pay_fail_001","order_id":"%s"}}}}
                """.formatted(gatewayOrderId).trim();
        String failSig = signatureVerifier.hmacSha256Hex(failBody, TEST_WEBHOOK_SECRET);

        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .header("X-Razorpay-Signature", failSig)
                        .header("X-Razorpay-Event-Id", "evt_fail_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(failBody))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/payments/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"));
    }

    private String seedAdminAndLogin(String email) throws Exception {
        User admin = new User();
        admin.setName("Phase5 Admin");
        admin.setEmail(email);
        admin.setPassword(passwordEncoder.encode("AdminPass123!"));
        admin.setRole("admin");
        admin.setStatus("approved");
        admin.setAccountStatus(AccountStatus.ACTIVE.name());
        User saved = userRepository.save(admin);

        UserRole role = new UserRole();
        role.setUserId(saved.getId());
        role.setRole("ADMIN");
        role.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
        role.setApprovedAt(Instant.now());
        userRoleRepository.save(role);

        return loginAndGetAccessToken(email, "AdminPass123!", "admin");
    }

    private String loginAndGetAccessToken(String email, String password, String appFlavor) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","appFlavor":"%s"}
                                """.formatted(email, password, appFlavor)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("accessToken").asText();
    }
}
