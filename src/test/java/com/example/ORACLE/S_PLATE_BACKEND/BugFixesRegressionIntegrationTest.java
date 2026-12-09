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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class BugFixesRegressionIntegrationTest {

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
    void lateOnlineDriverAutomaticallyReceivesReadyOrderAndAdminGetsPersistedDispatchAlert() throws Exception {
        String adminToken = seedAdminAndLogin("bugfix-admin-" + UUID.randomUUID() + "@test.com");

        // Seller setup
        String sellerEmail = "bugfix-seller-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bugfix Seller","email":"%s","password":"Password123!","role":"SELLER","businessName":"Bugfix Kitchen"}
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
                                {"cityId":"city-chittorgarh","name":"Bugfix Kitchen","description":"Demo","address":"Station Road","lat":24.8887,"lng":74.6269}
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
                                {"name":"Dal Makhani","description":"Rich","price":210.0,"category":"Mains","isVeg":true,"isAvailable":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String foodId = objectMapper.readTree(foodRes.getResponse().getContentAsString()).path("id").asText();

        // Buyer registers and places COD order BEFORE any driver is online
        String buyerEmail = "bugfix-buyer-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bugfix Buyer","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(buyerEmail)))
                .andExpect(status().isOk());
        String buyerToken = loginAndGetAccessToken(buyerEmail, "Password123!", "buyer");

        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"city-chittorgarh","label":"Home","addressLine":"10 Fort Road","lat":24.8850,"lng":74.6300,"isDefault":true}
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
                        .header("Idempotency-Key", "bugfix-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":"%s","paymentMethod":"COD"}
                                """.formatted(addressId)))
                .andExpect(status().isCreated())
                .andReturn();
        String orderId = objectMapper.readTree(orderRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":15}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dispatchAlert").value(true));

        outboxProcessor.processPendingBatch();

        // Admin should receive persisted DISPATCH_ALERT notification in /api/v1/notifications
        MvcResult adminNotifs = mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode adminItems = objectMapper.readTree(adminNotifs.getResponse().getContentAsString()).path("notifications");
        boolean hasDispatchAlert = false;
        for (JsonNode n : adminItems) {
            if ("DISPATCH_ALERT".equals(n.path("eventType").asText())) {
                hasDispatchAlert = true;
                break;
            }
        }
        assertTrue(hasDispatchAlert, "Admin notifications should persist role-targeted DISPATCH_ALERT");

        // Now a driver registers, gets approved, and goes online AFTER order was READY_FOR_PICKUP
        String driverEmail = "bugfix-driver-" + UUID.randomUUID() + "@test.com";
        MvcResult driverReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Late Rider","email":"%s","password":"Password123!","role":"DELIVERY","vehicleType":"Bike"}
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
                                {"isOnline":true,"lat":24.8887,"lng":74.6269,"cityId":"city-chittorgarh"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isOnline").value(true))
                .andExpect(jsonPath("$.cityId").value("city-chittorgarh"));

        // Verify waiting READY_FOR_PICKUP order was automatically offered to the newly online driver
        MvcResult offers = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driverToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode offerList = objectMapper.readTree(offers.getResponse().getContentAsString());
        assertTrue(offerList.isArray() && offerList.size() >= 1, "Newly online driver should receive waiting order offer");
        assertEquals(orderId, offerList.get(0).path("orderId").asText());
        assertEquals("OFFERED", offerList.get(0).path("status").asText());

        // Clean up online driver state so other integration tests expecting no online drivers in Chittorgarh stay isolated
        mockMvc.perform(patch("/api/v1/delivery/status")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isOnline\":false}"))
                .andExpect(status().isOk());
    }

    @Test
    void sellerCanUploadMenuImageAndPublicUrlServesUploadedBytes() throws Exception {
        String adminToken = seedAdminAndLogin("upload-admin-" + UUID.randomUUID() + "@test.com");

        String sellerEmail = "upload-seller-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Upload Seller","email":"%s","password":"Password123!","role":"SELLER","businessName":"Upload Kitchen"}
                                """.formatted(sellerEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String sellerId = objectMapper.readTree(sellerReg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/users/" + sellerId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        String sellerToken = loginAndGetAccessToken(sellerEmail, "Password123!", "seller");

        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01};
        MockMultipartFile validFile = new MockMultipartFile("file", "dish.png", "image/png", pngHeader);

        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/seller/media/upload")
                        .file(validFile)
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.relativePath").exists())
                .andExpect(jsonPath("$.imageUrl").exists())
                .andReturn();

        String relativePath = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("relativePath").asText();
        assertTrue(relativePath.startsWith("/uploads/menu/"));

        mockMvc.perform(get(relativePath))
                .andExpect(status().isOk())
                .andExpect(content().bytes(pngHeader));

        MockMultipartFile invalidFile = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "not an image".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/seller/media/upload")
                        .file(invalidFile)
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("UNSUPPORTED_IMAGE_TYPE"));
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
