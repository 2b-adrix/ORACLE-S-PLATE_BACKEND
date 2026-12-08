package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.AccountStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.OutboxEventRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.OutboxProcessor;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class Phase4RealtimeAndTrackingIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired private WebApplicationContext context;
    @Autowired private UserRepository userRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OutboxProcessor outboxProcessor;
    @Autowired private OutboxEventRepository outboxEventRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void unauthenticatedWebSocketHandshakeIsRejected() {
        HttpClient client = HttpClient.newHttpClient();
        CompletableFuture<WebSocket> future = client.newWebSocketBuilder()
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/events"), new WebSocket.Listener() {});
        CompletionException ex = assertThrows(CompletionException.class, () -> future.join());
        assertNotNull(ex.getCause());
    }

    @Test
    void outboxNotificationsAndLiveDriverTrackingDeliverOverWebSocketAndRest() throws Exception {
        String adminToken = seedAdminAndLogin("p4-admin-" + UUID.randomUUID() + "@test.com");

        // Register & approve Seller
        String sellerEmail = "p4-seller-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase4 Seller","email":"%s","password":"Password123!","role":"SELLER","businessName":"Phase4 Kitchen"}
                                """.formatted(sellerEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String sellerId = objectMapper.readTree(sellerReg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/users/" + sellerId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        String sellerToken = loginAndGetAccessToken(sellerEmail, "Password123!", "seller");

        // Create & approve restaurant + menu item
        MvcResult restRes = mockMvc.perform(post("/api/v1/seller/restaurants")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Udaipur Grill","cityId":"city-udaipur","address":"15 Fateh Sagar","lat":24.5854,"lng":73.7125}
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
                                {"name":"Dal Baati Churma","description":"Rajasthani Thali","price":240.0,"category":"Thali","isVeg":true,"isAvailable":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String foodId = objectMapper.readTree(foodRes.getResponse().getContentAsString()).path("id").asText();

        // Register & approve Driver
        String driverEmail = "p4-driver-" + UUID.randomUUID() + "@test.com";
        MvcResult driverReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase4 Driver","email":"%s","password":"Password123!","role":"DELIVERY","cityId":"city-udaipur","vehicleType":"Bike","vehicleNumber":"RJ27-9999","licenseNumber":"DL-77"}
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

        // Register Buyer & second unrelated Buyer
        String buyerEmail = "p4-buyer-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase4 Buyer","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(buyerEmail)))
                .andExpect(status().isOk());
        String buyerToken = loginAndGetAccessToken(buyerEmail, "Password123!", "buyer");

        String otherBuyerEmail = "p4-other-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Other Buyer","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(otherBuyerEmail)))
                .andExpect(status().isOk());
        String otherBuyerToken = loginAndGetAccessToken(otherBuyerEmail, "Password123!", "buyer");

        // Register Buyer FCM token
        mockMvc.perform(post("/api/v1/notifications/fcm-token")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"fcm-test-token-123","appFlavor":"buyer"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registered").value(true));

        // Open authenticated WebSocket session for Buyer
        BlockingQueue<String> receivedFrames = new LinkedBlockingQueue<>();
        HttpClient httpClient = HttpClient.newHttpClient();
        WebSocket ws = httpClient.newWebSocketBuilder()
                .header("Authorization", "Bearer " + buyerToken)
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/events"), new WebSocket.Listener() {
                    private final StringBuilder buffer = new StringBuilder();
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        buffer.append(data);
                        if (last) {
                            receivedFrames.add(buffer.toString());
                            buffer.setLength(0);
                        }
                        return WebSocket.Listener.super.onText(webSocket, data, last);
                    }
                })
                .get(5, TimeUnit.SECONDS);

        String connectedFrame = receivedFrames.poll(5, TimeUnit.SECONDS);
        assertNotNull(connectedFrame);
        assertTrue(connectedFrame.contains("\"eventType\":\"CONNECTED\""));

        // Buyer places order -> emits ORDER_PLACED outbox event
        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"city-udaipur","label":"Home","addressLine":"55 City Palace Road","lat":24.5764,"lng":73.6835,"isDefault":true}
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
                        .header("Idempotency-Key", "p4-idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":"%s","paymentMethod":"COD"}
                                """.formatted(addressId)))
                .andExpect(status().isCreated())
                .andReturn();
        String orderId = objectMapper.readTree(orderRes.getResponse().getContentAsString()).path("id").asText();

        outboxProcessor.processPendingBatch();

        // Buyer receives ORDER_PLACED on WebSocket & in Notifications API
        String orderPlacedFrame = awaitFrameContaining(receivedFrames, "ORDER_PLACED");
        assertNotNull(orderPlacedFrame, "Buyer should receive ORDER_PLACED over WebSocket");

        MvcResult notifRes = mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andReturn();
        String firstNotifId = objectMapper.readTree(notifRes.getResponse().getContentAsString())
                .path("notifications").get(0).path("id").asText();

        mockMvc.perform(patch("/api/v1/notifications/" + firstNotifId + "/read")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true));

        // Seller accepts & marks ready -> Driver accepts offer
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":15}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk());

        MvcResult offersRes = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driverToken))
                .andExpect(status().isOk())
                .andReturn();
        String assignId = objectMapper.readTree(offersRes.getResponse().getContentAsString()).get(0).path("id").asText();
        mockMvc.perform(post("/api/v1/delivery/assignments/" + assignId + "/accept")
                        .header("Authorization", "Bearer " + driverToken))
                .andExpect(status().isOk());

        outboxProcessor.processPendingBatch();

        // Driver pushes live GPS location -> Buyer receives DRIVER_LOCATION over WebSocket & REST tracking endpoint
        mockMvc.perform(post("/api/v1/tracking/location")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lat":24.5811,"lng":73.6999,"heading":90.0,"speedKmh":28.5}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeOrderIds[0]").value(orderId));

        String gpsFrame = awaitFrameContaining(receivedFrames, "DRIVER_LOCATION");
        assertNotNull(gpsFrame, "Buyer should receive live DRIVER_LOCATION over WebSocket");
        assertTrue(gpsFrame.contains("24.5811"));

        mockMvc.perform(get("/api/v1/tracking/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driverLat").value(24.5811))
                .andExpect(jsonPath("$.driverLng").value(73.6999))
                .andExpect(jsonPath("$.deliveryPersonName").value("Phase4 Driver"));

        // Unauthorized third-party buyer cannot track someone else's order
        mockMvc.perform(get("/api/v1/tracking/orders/" + orderId)
                        .header("Authorization", "Bearer " + otherBuyerToken))
                .andExpect(status().isForbidden());

        // Mark all notifications read
        mockMvc.perform(patch("/api/v1/notifications/read-all")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        assertTrue(outboxEventRepository.findAll().stream().anyMatch(e -> "PUBLISHED".equals(e.getStatus())));

        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
    }

    private String awaitFrameContaining(BlockingQueue<String> queue, String token) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            String frame = queue.poll(500, TimeUnit.MILLISECONDS);
            if (frame != null && frame.contains(token)) {
                return frame;
            }
        }
        return null;
    }

    private String seedAdminAndLogin(String email) throws Exception {
        User admin = new User();
        admin.setName("Ops Admin");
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
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.path("accessToken").asText();
    }
}
