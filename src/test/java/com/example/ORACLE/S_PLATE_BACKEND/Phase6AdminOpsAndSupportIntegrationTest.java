package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.AccountStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.OutboxProcessor;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class Phase6AdminOpsAndSupportIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private UserRepository userRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OutboxProcessor outboxProcessor;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void citiesSupportTicketsDeliveredReviewsAndAuditLogsWorkEndToEnd() throws Exception {
        String adminToken = seedAdminAndLogin("p6-admin-" + UUID.randomUUID() + "@test.com");

        // Buyer registration & login
        String buyerEmail = "p6-buyer-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase6 Buyer","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(buyerEmail)))
                .andExpect(status().isOk());
        String buyerToken = loginAndGetAccessToken(buyerEmail, "Password123!", "buyer");

        // Non-admin blocked from admin city/support/audit endpoints
        mockMvc.perform(get("/api/v1/admin/cities")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isForbidden());

        // Admin creates an inactive city -> excluded from /active -> activates it -> included in /active
        String cityName = "Jaipur-" + UUID.randomUUID().toString().substring(0, 6);
        MvcResult cityRes = mockMvc.perform(post("/api/v1/admin/cities")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","state":"Rajasthan","country":"India","centerLat":26.9124,"centerLng":75.7873,"isActive":false}
                                """.formatted(cityName)))
                .andExpect(status().isCreated())
                .andReturn();
        String cityId = objectMapper.readTree(cityRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(get("/api/v1/cities/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", not(hasItem(cityName))));

        mockMvc.perform(patch("/api/v1/admin/cities/" + cityId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));

        mockMvc.perform(get("/api/v1/cities/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem(cityName)));

        // Buyer opens support ticket -> Admin updates status -> Outbox delivers notification
        MvcResult ticketRes = mockMvc.perform(post("/api/v1/support/tickets")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"ORDER_ISSUE","subject":"Missing cutlery","description":"No spoons included"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn();
        String ticketId = objectMapper.readTree(ticketRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(get("/api/v1/support/tickets/my")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(ticketId));

        mockMvc.perform(patch("/api/v1/admin/support/tickets/" + ticketId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"RESOLVED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        outboxProcessor.processPendingBatch();

        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notifications[*].eventType", hasItem("SUPPORT_TICKET_UPDATED")));

        // Setup Seller + Restaurant + Food + Driver + Deliver an Order to test Order Review rules
        String sellerEmail = "p6-seller-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase6 Seller","email":"%s","password":"Password123!","role":"SELLER","businessName":"P6 Kitchen"}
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
                                {"name":"P6 Bistro","cityId":"%s","address":"99 Lake Road","lat":26.9124,"lng":75.7873}
                                """.formatted(cityId)))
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
                                {"name":"Kesar Lassi","description":"Sweet chilled lassi","price":90.0,"category":"Drinks","isVeg":true,"isAvailable":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String foodId = objectMapper.readTree(foodRes.getResponse().getContentAsString()).path("id").asText();

        String driverEmail = "p6-driver-" + UUID.randomUUID() + "@test.com";
        MvcResult driverReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phase6 Driver","email":"%s","password":"Password123!","role":"DELIVERY","cityId":"%s","vehicleType":"Bike"}
                                """.formatted(driverEmail, cityId)))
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
                                {"isOnline":true,"lat":26.9125,"lng":75.7874,"cityId":"%s"}
                                """.formatted(cityId)))
                .andExpect(status().isOk());

        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"%s","label":"Home","addressLine":"10 Lake View","lat":26.9150,"lng":75.7900,"isDefault":true}
                                """.formatted(cityId)))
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
                        .header("Idempotency-Key", "p6-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":"%s","paymentMethod":"COD"}
                                """.formatted(addressId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String deliveryOtp = orderJson.path("deliveryOtp").asText();
        double totalAmount = orderJson.path("totalAmount").asDouble();

        // Reviewing before delivery must fail with 400
        mockMvc.perform(post("/api/v1/reviews/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating":5.0,"comment":"Too early"}
                                """))
                .andExpect(status().isBadRequest());

        // Complete order lifecycle
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":10}"))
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
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + deliveryOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isOk());

        // Submit review after delivery -> 201, duplicate -> 409, public restaurant rating -> 4.5
        mockMvc.perform(post("/api/v1/reviews/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating":4.5,"comment":"Fresh and cold lassi!"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.restaurantId").value(restaurantId));

        mockMvc.perform(post("/api/v1/reviews/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating":5.0,"comment":"Duplicate"}
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/reviews/restaurants/" + restaurantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(1))
                .andExpect(jsonPath("$.averageRating").value(4.5));

        // Admin views audit logs
        MvcResult auditRes = mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode logs = objectMapper.readTree(auditRes.getResponse().getContentAsString());
        assertTrue(logs.size() >= 3);
    }

    private String seedAdminAndLogin(String email) throws Exception {
        User admin = new User();
        admin.setName("Phase6 Admin");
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
