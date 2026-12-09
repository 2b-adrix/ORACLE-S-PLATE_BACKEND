package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.AccountStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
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

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class CoreCodWorkflowIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private UserRepository userRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void endToEndCodWorkflowWithMultiRestaurantCartConflictAndDispatch() throws Exception {
        String adminToken = seedAdminAndLogin("ops-admin-" + UUID.randomUUID() + "@test.com");

        // 1. Register Seller, Buyer, and 2 Delivery Partners
        String sellerEmail = "seller-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Multi Outlet Seller","email":"%s","password":"Password123!","role":"SELLER","businessName":"Oracle Kitchens"}
                                """.formatted(sellerEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String sellerId = objectMapper.readTree(sellerReg.getResponse().getContentAsString()).path("user").path("id").asText();

        mockMvc.perform(post("/api/v1/admin/users/" + sellerId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        String sellerToken = loginAndGetAccessToken(sellerEmail, "Password123!", "seller");

        // 2. Seller creates two restaurants in Gangrar
        String restAId = createRestaurant(sellerToken, "Oracle Bistro", "city-gangrar", 25.0488, 74.6226);
        String restBId = createRestaurant(sellerToken, "Royal Tandoor", "city-gangrar", 25.0510, 74.6250);

        // Unapproved restaurant cannot go online
        mockMvc.perform(patch("/api/v1/seller/restaurants/" + restAId + "/online")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isOnline\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("RESTAURANT_NOT_APPROVED"));

        // Admin approves both restaurants -> Seller turns both online
        mockMvc.perform(post("/api/v1/admin/restaurants/" + restAId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"));
        mockMvc.perform(post("/api/v1/admin/restaurants/" + restBId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/seller/restaurants/" + restAId + "/online")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isOnline\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isOnline").value(true));
        mockMvc.perform(patch("/api/v1/seller/restaurants/" + restBId + "/online")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isOnline\":true}"))
                .andExpect(status().isOk());

        // 3. Add menu items to each restaurant
        String itemAId = addMenuItem(sellerToken, restAId, "Paneer Tikka", 220.0);
        String itemBId = addMenuItem(sellerToken, restBId, "Dal Baati", 180.0);

        // 4. Buyer registers, discovers restaurants in Gangrar, tests single-restaurant cart conflict
        String buyerEmail = "buyer-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Buyer One","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(buyerEmail)))
                .andExpect(status().isOk());
        String buyerToken = loginAndGetAccessToken(buyerEmail, "Password123!", "buyer");

        mockMvc.perform(get("/api/v1/restaurants?cityId=city-gangrar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItems(restAId, restBId)));

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + itemAId + "\",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurantId").value(restAId))
                .andExpect(jsonPath("$.totalQuantity").value(2));

        // Adding item from Restaurant B must fail with 409 CART_RESTAURANT_CONFLICT and exact message
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + itemBId + "\",\"quantity\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CART_RESTAURANT_CONFLICT"))
                .andExpect(jsonPath("$.message").value(
                        "Your cart already contains items from another restaurant. Clear your existing cart and add this item?"));

        // Retry with replaceCart=true -> succeeds and switches cart to Restaurant B
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + itemBId + "\",\"quantity\":2,\"replaceCart\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurantId").value(restBId))
                .andExpect(jsonPath("$.itemSubtotal").value(360.0));

        // 5. Buyer adds address, gets checkout quote, places COD order with Idempotency-Key
        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"city-gangrar","label":"Home","addressLine":"12 Station Road","lat":25.0550,"lng":74.6300}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String addressId = objectMapper.readTree(addrRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/checkout/quote")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addressId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemSubtotal").value(360.0))
                .andExpect(jsonPath("$.taxAmount").value(18.0))
                .andExpect(jsonPath("$.deliveryFee").value(25.0))
                .andExpect(jsonPath("$.totalAmount").value(403.0));

        String idemKey = "idem-" + UUID.randomUUID();
        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addressId + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AWAITING_SELLER"))
                .andExpect(jsonPath("$.totalAmount").value(403.0))
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String deliveryOtp = orderJson.path("deliveryOtp").asText();
        assertTrue(deliveryOtp.matches("\\d{6}"));

        // Retry with same Idempotency-Key returns same order
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerToken)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addressId + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(orderId));

        // Cart must now be empty
        mockMvc.perform(get("/api/v1/cart")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalQuantity").value(0));

        // 6. Register & approve two delivery partners: D1 (~1km away), D2 (~7km away - requires radius expansion)
        String d1Token = registerApproveOnlineDriver(adminToken, "d1-" + UUID.randomUUID() + "@test.com", 25.0520, 74.6260);
        String d2Token = registerApproveOnlineDriver(adminToken, "d2-" + UUID.randomUUID() + "@test.com", 25.1150, 74.6250);

        // 7. Seller accepts -> preparing -> ready (triggers auto-dispatch to D1 within 5km)
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":15}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/preparing")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PREPARING"));

        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_PICKUP"));

        // D1 receives offer, rejects it -> dispatch expands to 10km and offers to D2
        MvcResult d1Offers = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + d1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andReturn();
        String d1AssignId = objectMapper.readTree(d1Offers.getResponse().getContentAsString()).get(0).path("id").asText();

        mockMvc.perform(post("/api/v1/delivery/assignments/" + d1AssignId + "/reject")
                        .header("Authorization", "Bearer " + d1Token))
                .andExpect(status().isNoContent());

        MvcResult d2Offers = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + d2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].searchRadiusKm").value(10))
                .andReturn();
        String d2AssignId = objectMapper.readTree(d2Offers.getResponse().getContentAsString()).get(0).path("id").asText();

        // D2 accepts
        mockMvc.perform(post("/api/v1/delivery/assignments/" + d2AssignId + "/accept")
                        .header("Authorization", "Bearer " + d2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        // Re-accepting fails with 409
        mockMvc.perform(post("/api/v1/delivery/assignments/" + d2AssignId + "/accept")
                        .header("Authorization", "Bearer " + d2Token))
                .andExpect(status().isConflict());

        // D2 confirms pickup -> OUT_FOR_DELIVERY
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/pickup")
                        .header("Authorization", "Bearer " + d2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"));

        // COD delivery requires valid customer OTP and collected cash >= total
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + d2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"otp":"%s","codCollectedAmount":100.0}
                                """.formatted(deliveryOtp)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("COD_AMOUNT_REQUIRED"));

        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + d2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"otp":"%s","codCollectedAmount":403.0}
                                """.formatted(deliveryOtp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.codCollectionStatus").value("COLLECTED"));

        // D2 earnings reflect completed delivery & COD cash
        mockMvc.perform(get("/api/v1/delivery/earnings")
                        .header("Authorization", "Bearer " + d2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedDeliveries").value(1))
                .andExpect(jsonPath("$.codCashCollected").value(403.0));
    }

    private String createRestaurant(String sellerToken, String name, String cityId, double lat, double lng) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/seller/restaurants")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","cityId":"%s","address":"Main Road","lat":%s,"lng":%s}
                                """.formatted(name, cityId, lat, lng)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("id").asText();
    }

    private String addMenuItem(String sellerToken, String restaurantId, String name, double price) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/seller/restaurants/" + restaurantId + "/menu")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","description":"Freshly made","price":%s,"category":"Main","isVeg":true,"isAvailable":true}
                                """.formatted(name, price)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("id").asText();
    }

    private String registerApproveOnlineDriver(String adminToken, String email, double lat, double lng) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Rider","email":"%s","password":"Password123!","role":"DELIVERY","cityId":"city-gangrar","vehicleType":"Bike"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        String driverId = objectMapper.readTree(reg.getResponse().getContentAsString()).path("user").path("id").asText();

        mockMvc.perform(post("/api/v1/admin/delivery-partners/" + driverId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kycStatus").value("APPROVED"));

        String driverToken = loginAndGetAccessToken(email, "Password123!", "delivery");
        mockMvc.perform(patch("/api/v1/delivery/status")
                        .header("Authorization", "Bearer " + driverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isOnline":true,"lat":%s,"lng":%s,"cityId":"city-gangrar"}
                                """.formatted(lat, lng)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isOnline").value(true));
        return driverToken;
    }

    private String loginAndGetAccessToken(String email, String password, String flavor) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","appFlavor":"%s"}
                                """.formatted(email, password, flavor)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.path("accessToken").asText();
    }

    @Test
    void adminManualDriverAssignmentAlertAndBuyerCancellation() throws Exception {
        String adminToken = seedAdminAndLogin("ops2-admin-" + UUID.randomUUID() + "@test.com");

        // Setup seller + approved online restaurant + item
        String sellerEmail = "seller2-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Seller Two","email":"%s","password":"Password123!","role":"SELLER"}
                                """.formatted(sellerEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String sellerId = objectMapper.readTree(sellerReg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/users/" + sellerId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        String sellerToken = loginAndGetAccessToken(sellerEmail, "Password123!", "seller");

        String restId = createRestaurant(sellerToken, "Chittor Kitchen", "city-chittorgarh", 24.8887, 74.6269);
        mockMvc.perform(post("/api/v1/admin/restaurants/" + restId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/seller/restaurants/" + restId + "/online")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isOnline\":true}"))
                .andExpect(status().isOk());
        String itemId = addMenuItem(sellerToken, restId, "Kachori", 50.0);

        // Setup buyer + address
        String buyerEmail = "buyer2-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Buyer Two","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(buyerEmail)))
                .andExpect(status().isOk());
        String buyerToken = loginAndGetAccessToken(buyerEmail, "Password123!", "buyer");

        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"city-chittorgarh","label":"Work","addressLine":"Fort Road","lat":24.8900,"lng":74.6300}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String addressId = objectMapper.readTree(addrRes.getResponse().getContentAsString()).path("id").asText();

        // Order 1: buyer cancels while AWAITING_SELLER
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + itemId + "\",\"quantity\":1}"))
                .andExpect(status().isOk());
        MvcResult o1Res = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerToken)
                        .header("Idempotency-Key", "k1-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addressId + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String o1Id = objectMapper.readTree(o1Res.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/orders/" + o1Id + "/cancel")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Changed mind\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // Order 2: ready for pickup with NO online drivers in Chittorgarh -> dispatchAlert=true -> Admin assigns driver manually
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + itemId + "\",\"quantity\":2}"))
                .andExpect(status().isOk());
        MvcResult o2Res = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerToken)
                        .header("Idempotency-Key", "k2-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addressId + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String o2Id = objectMapper.readTree(o2Res.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/seller/orders/" + o2Id + "/accept")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + o2Id + "/ready")
                        .header("Authorization", "Bearer " + sellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dispatchAlert").value(true));

        // Register approved driver (even offline) and manually assign via Admin
        String driverEmail = "manual-d-" + UUID.randomUUID() + "@test.com";
        MvcResult dReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Manual Rider","email":"%s","password":"Password123!","role":"DELIVERY","cityId":"city-chittorgarh"}
                                """.formatted(driverEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String driverId = objectMapper.readTree(dReg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/delivery-partners/" + driverId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/orders/" + o2Id + "/assign-driver")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryPartnerId\":\"" + driverId + "\",\"reason\":\"Manual override\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryPersonId").value(driverId))
                .andExpect(jsonPath("$.dispatchAlert").value(false));
    }

    private String seedAdminAndLogin(String email) throws Exception {
        User admin = new User();
        admin.setName("Ops Admin");
        admin.setEmail(email);
        admin.setPassword(passwordEncoder.encode("AdminPass123!"));
        admin.setRole("admin");
        admin.setStatus("approved");
        admin.setAccountStatus(AccountStatus.ACTIVE.name());
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        admin = userRepository.save(admin);

        UserRole role = new UserRole();
        role.setUserId(admin.getId());
        role.setRole("ADMIN");
        role.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
        userRoleRepository.save(role);

        return loginAndGetAccessToken(email, "AdminPass123!", "admin");
    }
}
