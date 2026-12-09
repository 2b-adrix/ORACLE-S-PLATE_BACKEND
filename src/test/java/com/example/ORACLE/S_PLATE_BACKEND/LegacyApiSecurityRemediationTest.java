package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.AccountStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.NotificationEntity;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.NotificationRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.OutboxEvent;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.OutboxEventRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.finance.FinancialLedgerEntry;
import com.example.ORACLE.S_PLATE_BACKEND.finance.FinancialLedgerRepository;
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
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class LegacyApiSecurityRemediationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private UserRepository userRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private FinancialLedgerRepository ledgerRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private NotificationRepository notificationRepository;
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
    void legacyRawOrderCreationIsBlockedAndLegacyOrderStatusAccessAndTransitionsAreStrictlyAuthorized() throws Exception {
        String adminToken = seedAdminAndLogin("sec-admin-" + UUID.randomUUID() + "@test.com");

        // Create dedicated active city so driver discovery is isolated
        String cityName = "SecCity-" + UUID.randomUUID().toString().substring(0, 6);
        MvcResult cityRes = mockMvc.perform(post("/api/v1/admin/cities")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","state":"Rajasthan","country":"India","centerLat":24.5854,"centerLng":73.7125,"isActive":true}
                                """.formatted(cityName)))
                .andExpect(status().isCreated())
                .andReturn();
        String cityId = objectMapper.readTree(cityRes.getResponse().getContentAsString()).path("id").asText();

        // Register Buyers A & B
        UserSession buyerA = registerAndLoginBuyer("sec-buyera-" + UUID.randomUUID() + "@test.com", "Buyer A");
        UserSession buyerB = registerAndLoginBuyer("sec-buyerB-" + UUID.randomUUID() + "@test.com", "Buyer B");

        // Register & approve Sellers A & B + Restaurants
        UserSession sellerA = registerApproveAndLoginSeller(adminToken, "sec-sellera-" + UUID.randomUUID() + "@test.com", "Seller A");
        UserSession sellerB = registerApproveAndLoginSeller(adminToken, "sec-sellerb-" + UUID.randomUUID() + "@test.com", "Seller B");
        String restA = createApprovedOnlineRestaurant(adminToken, sellerA.token(), cityId, "Kitchen A", 24.5854, 73.7125);
        String foodA = addMenuItem(sellerA.token(), restA, "Thali A", 150.0);

        // Register & approve Drivers A & B
        UserSession driverA = registerApproveAndLoginDriver(adminToken, cityId, "sec-drivera-" + UUID.randomUUID() + "@test.com", "Driver A", 24.5855, 73.7126);
        UserSession driverB = registerApproveAndLoginDriver(adminToken, cityId, "sec-driverb-" + UUID.randomUUID() + "@test.com", "Driver B", 24.5990, 73.7300);

        // 1. Legacy raw order creation POST /api/orders must be rejected (410 Gone) and persist nothing
        long orderCountBefore = orderRepository.count();
        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"address":"Bypass Street","items":[{"name":"Free Item","price":0.0,"quantity":5}]}
                                """))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.error").value("LEGACY_ENDPOINT_DISABLED"));
        assertEquals(orderCountBefore, orderRepository.count());

        // Create real V1 order for Buyer A
        String addrId = createBuyerAddress(buyerA.token(), cityId, "10 Main Rd", 24.5880, 73.7150);
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"foodItemId":"%s","quantity":2,"replaceCart":false}
                                """.formatted(foodA)))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .header("Idempotency-Key", "sec-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":"%s","paymentMethod":"COD"}
                                """.formatted(addrId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String deliveryOtp = orderJson.path("deliveryOtp").asText();
        assertTrue(deliveryOtp.matches("\\d{6}"));
        double totalAmount = orderJson.path("totalAmount").asDouble();

        // 2. Unauthorized status updates via PUT /api/orders/{id}/status
        // Seller B cannot modify Seller A's order
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + sellerB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isForbidden());

        // Buyer A cannot set status to DELIVERED or PREPARING
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isForbidden());

        // Buyer B cannot cancel Buyer A's order
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + buyerB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isForbidden());

        // Driver A cannot self-assign or update unassigned order
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"OUT_FOR_DELIVERY","deliveryPersonId":"%s"}
                                """.formatted(driverA.userId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("SELF_ASSIGNMENT_FORBIDDEN"));

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"OUT_FOR_DELIVERY\"}"))
                .andExpect(status().isForbidden());

        // 3. Invalid state transition rejected: Seller A cannot jump AWAITING_SELLER -> READY_FOR_PICKUP or DELIVERED
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + sellerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READY_FOR_PICKUP\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_ORDER_TRANSITION"));

        // Valid Seller A transitions via legacy endpoint delegate cleanly to V1 workflow
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + sellerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + sellerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"READY_FOR_PICKUP\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_PICKUP"));

        // 4. GET /api/orders/status/{status}: Unassigned order is NOT visible to drivers before acceptance
        mockMvc.perform(get("/api/orders/status/READY_FOR_PICKUP")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(orderId))));

        // Buyer & Seller cannot query /api/orders/status/{status}
        mockMvc.perform(get("/api/orders/status/READY_FOR_PICKUP")
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isForbidden());

        // Admin CAN query /api/orders/status/{status}
        mockMvc.perform(get("/api/orders/status/READY_FOR_PICKUP")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(orderId)));

        // Driver A accepts the dispatched offer via V1 dispatch
        MvcResult offersRes = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk())
                .andReturn();
        String assignmentId = objectMapper.readTree(offersRes.getResponse().getContentAsString()).get(0).path("id").asText();

        mockMvc.perform(post("/api/v1/delivery/assignments/" + assignmentId + "/accept")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk());

        // Now Driver A sees the assigned order via /api/orders/status/READY_FOR_PICKUP, Driver B still does NOT
        mockMvc.perform(get("/api/orders/status/READY_FOR_PICKUP")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(orderId)));

        mockMvc.perform(get("/api/orders/status/READY_FOR_PICKUP")
                        .header("Authorization", "Bearer " + driverB.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(orderId))));

        // Driver B still cannot update Driver A's assigned order
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"OUT_FOR_DELIVERY\"}"))
                .andExpect(status().isForbidden());

        // Driver A cannot skip pickup and jump directly to DELIVERED
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_ORDER_TRANSITION"));

        // Driver A picks up via legacy status endpoint -> OUT_FOR_DELIVERY
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"OUT_FOR_DELIVERY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"));

        // Legacy endpoint cannot bypass delivery OTP verification even with full COD amount
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_REQUIRED"));

        String wrongOtp = "000000".equals(deliveryOtp) ? "111111" : "000000";
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"otp\":\"" + wrongOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_DELIVERY_OTP"));

        // COD delivery requires codCollectedAmount >= total even with valid OTP
        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"otp\":\"" + deliveryOtp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("COD_AMOUNT_REQUIRED"));

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"otp\":\"" + deliveryOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    void legacyCartEnforcesOwnershipPricingAndSingleRestaurantRule() throws Exception {
        String adminToken = seedAdminAndLogin("sec-cart-admin-" + UUID.randomUUID() + "@test.com");
        String cityId = createCity(adminToken, "CartCity-" + UUID.randomUUID().toString().substring(0, 6));

        UserSession buyerA = registerAndLoginBuyer("sec-cart-buyera-" + UUID.randomUUID() + "@test.com", "Cart Buyer A");
        UserSession buyerB = registerAndLoginBuyer("sec-cart-buyerb-" + UUID.randomUUID() + "@test.com", "Cart Buyer B");
        UserSession seller = registerApproveAndLoginSeller(adminToken, "sec-cart-seller-" + UUID.randomUUID() + "@test.com", "Cart Seller");

        String rest1 = createApprovedOnlineRestaurant(adminToken, seller.token(), cityId, "Rest One", 24.58, 73.71);
        String rest2 = createApprovedOnlineRestaurant(adminToken, seller.token(), cityId, "Rest Two", 24.58, 73.71);
        String food1 = addMenuItem(seller.token(), rest1, "Paneer Bowl", 220.0);
        String food2 = addMenuItem(seller.token(), rest2, "Pizza Slice", 180.0);

        // 1. Buyer B cannot access or mutate Buyer A's legacy cart
        mockMvc.perform(get("/api/cart/" + buyerA.userId())
                        .header("Authorization", "Bearer " + buyerB.token()))
                .andExpect(status().isForbidden());

        // 2. Spoofed item without foodItemId is rejected
        mockMvc.perform(post("/api/cart/" + buyerA.userId())
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Hacked Free Food","price":1.0,"quantity":1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("FOOD_ITEM_ID_REQUIRED"));

        // 3. Adding food1 ignores client price and uses authoritative DB price (220.0)
        mockMvc.perform(post("/api/cart/" + buyerA.userId())
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"foodItemId":"%s","price":1.0,"quantity":2}
                                """.formatted(food1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(220.0))
                .andExpect(jsonPath("$.quantity").value(2));

        // 4. Adding food2 from another restaurant via legacy cart endpoint is blocked with 409 Conflict
        mockMvc.perform(post("/api/cart/" + buyerA.userId())
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"foodItemId":"%s","quantity":1}
                                """.formatted(food2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CART_RESTAURANT_CONFLICT"));
    }

    @Test
    void legacyAndV1ReviewsEnforcePurchaseDeliveryItemMembershipAndAuthorIdentity() throws Exception {
        String adminToken = seedAdminAndLogin("sec-rev-admin-" + UUID.randomUUID() + "@test.com");
        String cityId = createCity(adminToken, "RevCity-" + UUID.randomUUID().toString().substring(0, 6));

        UserSession buyerA = registerAndLoginBuyer("sec-rev-buyera-" + UUID.randomUUID() + "@test.com", "Real Buyer");
        UserSession buyerB = registerAndLoginBuyer("sec-rev-buyerb-" + UUID.randomUUID() + "@test.com", "Other Buyer");
        UserSession seller = registerApproveAndLoginSeller(adminToken, "sec-rev-seller-" + UUID.randomUUID() + "@test.com", "Rev Seller");
        UserSession driver = registerApproveAndLoginDriver(adminToken, cityId, "sec-rev-driver-" + UUID.randomUUID() + "@test.com", "Rev Driver", 24.5855, 73.7126);

        String rest = createApprovedOnlineRestaurant(adminToken, seller.token(), cityId, "Rev Kitchen", 24.5854, 73.7125);
        String orderedFood = addMenuItem(seller.token(), rest, "Masala Chai", 40.0);
        String unorderedFood = addMenuItem(seller.token(), rest, "Samosa", 30.0);

        // 1. Legacy review without orderId is rejected
        mockMvc.perform(post("/api/reviews/" + orderedFood)
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating":5.0,"comment":"Fake unverified review"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("ORDER_ID_REQUIRED"));

        // Place an order for orderedFood
        String addrId = createBuyerAddress(buyerA.token(), cityId, "22 Tea Lane", 24.5870, 73.7140);
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"foodItemId":"%s","quantity":1,"replaceCart":false}
                                """.formatted(orderedFood)))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .header("Idempotency-Key", "rev-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":"%s","paymentMethod":"COD"}
                                """.formatted(addrId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String deliveryOtp = orderJson.path("deliveryOtp").asText();
        double totalAmount = orderJson.path("totalAmount").asDouble();

        // 2. Legacy review on undelivered order is rejected
        mockMvc.perform(post("/api/reviews/" + orderedFood)
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","rating":5.0,"comment":"Not delivered yet"}
                                """.formatted(orderId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("ORDER_NOT_DELIVERED"));

        // Deliver the order
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + seller.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":10}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + seller.token()))
                .andExpect(status().isOk());
        MvcResult offersRes = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driver.token()))
                .andExpect(status().isOk())
                .andReturn();
        String assignmentId = objectMapper.readTree(offersRes.getResponse().getContentAsString()).get(0).path("id").asText();
        mockMvc.perform(post("/api/v1/delivery/assignments/" + assignmentId + "/accept")
                        .header("Authorization", "Bearer " + driver.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/pickup")
                        .header("Authorization", "Bearer " + driver.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driver.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + deliveryOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isOk());

        // 3. Buyer B cannot review Buyer A's delivered order (legacy or V1)
        mockMvc.perform(post("/api/reviews/" + orderedFood)
                        .header("Authorization", "Bearer " + buyerB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","rating":1.0,"comment":"Impersonation"}
                                """.formatted(orderId)))
                .andExpect(status().isForbidden());

        // 4. Cannot review an item not belonging to the delivered order (legacy & V1)
        mockMvc.perform(post("/api/reviews/" + unorderedFood)
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","rating":4.0,"comment":"Did not order this"}
                                """.formatted(orderId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("FOOD_ITEM_NOT_IN_ORDER"));

        mockMvc.perform(post("/api/v1/reviews/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating":4.0,"comment":"Wrong item","foodItemId":"%s"}
                                """.formatted(unorderedFood)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("FOOD_ITEM_NOT_IN_ORDER"));

        // 5. Buyer A submits valid legacy review -> succeeds, overwrites spoofed userName, blocks duplicate
        mockMvc.perform(post("/api/reviews/" + orderedFood)
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","userName":"Spoofed Admin","rating":4.5,"comment":"Great chai"}
                                """.formatted(orderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(buyerA.userId()))
                .andExpect(jsonPath("$.userName").value("Real Buyer"))
                .andExpect(jsonPath("$.orderId").value(orderId));

        mockMvc.perform(post("/api/reviews/" + orderedFood)
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","rating":5.0,"comment":"Duplicate"}
                                """.formatted(orderId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("REVIEW_ALREADY_EXISTS"));

        // Buyer B cannot read Buyer A's order review directly
        mockMvc.perform(get("/api/v1/reviews/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerB.token()))
                .andExpect(status().isForbidden());
    }

    @Test
    void deliveryOtpIsEnforcedAcrossV1AndLegacyApisForPrepaidAndCodAndCannotBeBypassed() throws Exception {
        String adminToken = seedAdminAndLogin("sec-otp-admin-" + UUID.randomUUID() + "@test.com");
        String cityId = createCity(adminToken, "OtpCity-" + UUID.randomUUID().toString().substring(0, 6));

        UserSession buyerA = registerAndLoginBuyer("sec-otp-buyera-" + UUID.randomUUID() + "@test.com", "OTP Buyer A");
        UserSession buyerB = registerAndLoginBuyer("sec-otp-buyerb-" + UUID.randomUUID() + "@test.com", "OTP Buyer B");
        UserSession seller = registerApproveAndLoginSeller(adminToken, "sec-otp-seller-" + UUID.randomUUID() + "@test.com", "OTP Seller");
        UserSession driverA = registerApproveAndLoginDriver(adminToken, cityId, "sec-otp-drivera-" + UUID.randomUUID() + "@test.com", "OTP Driver A", 24.5855, 73.7126);
        UserSession driverB = registerApproveAndLoginDriver(adminToken, cityId, "sec-otp-driverb-" + UUID.randomUUID() + "@test.com", "OTP Driver B", 24.5990, 73.7300);

        String rest = createApprovedOnlineRestaurant(adminToken, seller.token(), cityId, "OTP Kitchen", 24.5854, 73.7125);
        String food = addMenuItem(seller.token(), rest, "Thali Special", 210.0);
        String addrId = createBuyerAddress(buyerA.token(), cityId, "45 OTP Lane", 24.5875, 73.7145);

        // Place a PREPAID (RAZORPAY) order to prove prepaid deliveries also require OTP
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + food + "\",\"quantity\":1,\"replaceCart\":false}"))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .header("Idempotency-Key", "otp-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addrId + "\",\"paymentMethod\":\"RAZORPAY\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String initialOtp = orderJson.path("deliveryOtp").asText();
        assertTrue(initialOtp.matches("\\d{6}"));

        // Stored DB column must hold a salted BCrypt hash, never the raw OTP
        Order storedOrder = orderRepository.findById(orderId).orElseThrow();
        assertNotNull(storedOrder.getDeliveryOtpHash());
        assertNotEquals(initialOtp, storedOrder.getDeliveryOtpHash());
        assertTrue(storedOrder.getDeliveryOtpHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches(initialOtp, storedOrder.getDeliveryOtpHash()));

        // Raw OTP must not leak into GET order/status responses or outbox/notifications
        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryOtp").value(nullValue()));

        for (OutboxEvent evt : outboxEventRepository.findAll()) {
            assertFalse(evt.getPayloadJson().contains(initialOtp));
        }
        for (NotificationEntity n : notificationRepository.findAll()) {
            assertFalse(n.getBody().contains(initialOtp));
            if (n.getDataJson() != null) {
                assertFalse(n.getDataJson().contains(initialOtp));
            }
        }

        // Only the owning buyer can rotate/retrieve a new delivery OTP
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerB.token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + seller.token()))
                .andExpect(status().isForbidden());

        // Move order through kitchen & dispatch to Driver A
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + seller.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":10}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + seller.token()))
                .andExpect(status().isOk());

        MvcResult offersRes = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk())
                .andReturn();
        String assignmentId = objectMapper.readTree(offersRes.getResponse().getContentAsString()).get(0).path("id").asText();
        mockMvc.perform(post("/api/v1/delivery/assignments/" + assignmentId + "/accept")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/pickup")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk());

        // Driver A cannot complete prepaid delivery via V1 or legacy without OTP or with wrong OTP
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_REQUIRED"));

        String wrongOtp = "000000".equals(initialOtp) ? "111111" : "000000";
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + wrongOtp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_DELIVERY_OTP"));

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_REQUIRED"));

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"otp\":\"" + wrongOtp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_DELIVERY_OTP"));

        // Driver B cannot complete Driver A's order even if Driver B obtains the valid OTP
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + initialOtp + "\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"otp\":\"" + initialOtp + "\"}"))
                .andExpect(status().isForbidden());

        // Buyer regenerates OTP -> old OTP becomes invalid and new OTP completes delivery
        Order dbOrder2 = orderRepository.findById(orderId).orElseThrow();
        dbOrder2.setDeliveryOtpLastGeneratedAt(Instant.now().minusSeconds(65));
        orderRepository.save(dbOrder2);

        MvcResult otpRes = mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isOk())
                .andReturn();
        String rotatedOtp = objectMapper.readTree(otpRes.getResponse().getContentAsString()).path("deliveryOtp").asText();
        assertTrue(rotatedOtp.matches("\\d{6}"));

        if (!rotatedOtp.equals(initialOtp)) {
            mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                            .header("Authorization", "Bearer " + driverA.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"otp\":\"" + initialOtp + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("INVALID_DELIVERY_OTP"));
        }

        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + rotatedOtp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    void deliveryOtpSecurityFullPropertyVerification() throws Exception {
        String adminToken = seedAdminAndLogin("sec-otp2-admin-" + UUID.randomUUID() + "@test.com");
        String cityId = createCity(adminToken, "Otp2City-" + UUID.randomUUID().toString().substring(0, 6));

        UserSession buyerA = registerAndLoginBuyer("sec-otp2-buyera-" + UUID.randomUUID() + "@test.com", "OTP2 Buyer A");
        UserSession seller = registerApproveAndLoginSeller(adminToken, "sec-otp2-seller-" + UUID.randomUUID() + "@test.com", "OTP2 Seller");
        UserSession driverA = registerApproveAndLoginDriver(adminToken, cityId, "sec-otp2-drivera-" + UUID.randomUUID() + "@test.com", "OTP2 Driver A", 24.5855, 73.7126);
        UserSession driverB = registerApproveAndLoginDriver(adminToken, cityId, "sec-otp2-driverb-" + UUID.randomUUID() + "@test.com", "OTP2 Driver B", 24.5990, 73.7300);

        String rest = createApprovedOnlineRestaurant(adminToken, seller.token(), cityId, "OTP2 Kitchen", 24.5854, 73.7125);
        String food = addMenuItem(seller.token(), rest, "Paneer Tikka", 250.0);
        String addrId = createBuyerAddress(buyerA.token(), cityId, "100 OTP Rd", 24.5875, 73.7145);

        // Place a COD order
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + food + "\",\"quantity\":1,\"replaceCart\":false}"))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .header("Idempotency-Key", "otp2-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addrId + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String initialOtp = orderJson.path("deliveryOtp").asText();
        double totalAmount = orderJson.path("totalAmount").asDouble();

        // Move to OUT_FOR_DELIVERY assigned to Driver A
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + seller.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":10}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + seller.token()))
                .andExpect(status().isOk());
        MvcResult offersRes = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk())
                .andReturn();
        String assignmentId = objectMapper.readTree(offersRes.getResponse().getContentAsString()).get(0).path("id").asText();
        mockMvc.perform(post("/api/v1/delivery/assignments/" + assignmentId + "/accept")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/pickup")
                        .header("Authorization", "Bearer " + driverA.token()))
                .andExpect(status().isOk());

        // 1. Missing OTP on V1 and Legacy endpoints -> 400 Bad Request
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_REQUIRED"));

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERED\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_REQUIRED"));

        // 2. Cross-driver delivery completion attempt -> 403 Forbidden
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + initialOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isForbidden());

        // 3. Failed attempts tracking & brute force rate limiting
        String badOtp = "999999".equals(initialOtp) ? "888888" : "999999";
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                            .header("Authorization", "Bearer " + driverA.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"otp\":\"" + badOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("INVALID_DELIVERY_OTP"));
        }

        // 5th failed attempt triggers 429 TOO_MANY_REQUESTS / MAX_ATTEMPTS_EXCEEDED
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + badOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_MAX_ATTEMPTS_EXCEEDED"));

        // Even with correct OTP, delivery is blocked once max attempts exceeded until regenerated
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + initialOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_MAX_ATTEMPTS_EXCEEDED"));

        // 4. Buyer regenerates OTP -> resets failed attempts & invalidates old OTP
        Order oForRegen = orderRepository.findById(orderId).orElseThrow();
        oForRegen.setDeliveryOtpLastGeneratedAt(Instant.now().minusSeconds(65));
        orderRepository.save(oForRegen);

        MvcResult newOtpRes = mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isOk())
                .andReturn();
        String freshOtp = objectMapper.readTree(newOtpRes.getResponse().getContentAsString()).path("deliveryOtp").asText();
        assertTrue(freshOtp.matches("\\d{6}"));

        // 5. Expired OTP rejection test
        Order dbOrder = orderRepository.findById(orderId).orElseThrow();
        dbOrder.setDeliveryOtpCreatedAt(java.time.Instant.now().minus(25, java.time.temporal.ChronoUnit.HOURS));
        orderRepository.save(dbOrder);

        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + freshOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DELIVERY_OTP_EXPIRED"));

        // Regenerate valid unexpired OTP
        Order oForRegen2 = orderRepository.findById(orderId).orElseThrow();
        oForRegen2.setDeliveryOtpLastGeneratedAt(Instant.now().minusSeconds(65));
        orderRepository.save(oForRegen2);

        MvcResult unexpiredOtpRes = mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isOk())
                .andReturn();
        String validOtp = objectMapper.readTree(unexpiredOtpRes.getResponse().getContentAsString()).path("deliveryOtp").asText();

        // 6. COD verification checks: insufficient cash collected rejected
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + validOtp + "\",\"codCollectedAmount\":10.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("COD_AMOUNT_REQUIRED"));

        // 7. Successful delivery with valid OTP & COD cash collection
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + validOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));

        // 8. Replay protection: Attempting delivery on already DELIVERED order fails with 409 CONFLICT
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + driverA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + validOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_ORDER_TRANSITION"));
    }

    @Test
    void deliveryOtpRegenerationCooldownAndRateLimitTest() throws Exception {
        String adminToken = seedAdminAndLogin("regen-admin-" + UUID.randomUUID() + "@test.com");
        String cityId = createCity(adminToken, "RegenCity-" + UUID.randomUUID().toString().substring(0, 6));

        UserSession buyerA = registerAndLoginBuyer("regen-buyera-" + UUID.randomUUID() + "@test.com", "Regen Buyer A");
        UserSession buyerB = registerAndLoginBuyer("regen-buyerb-" + UUID.randomUUID() + "@test.com", "Regen Buyer B");
        UserSession seller = registerApproveAndLoginSeller(adminToken, "regen-seller-" + UUID.randomUUID() + "@test.com", "Regen Seller");

        String rest = createApprovedOnlineRestaurant(adminToken, seller.token(), cityId, "Regen Kitchen", 24.5854, 73.7125);
        String food = addMenuItem(seller.token(), rest, "Regen Thali", 180.0);
        String addrId = createBuyerAddress(buyerA.token(), cityId, "200 Regen St", 24.5875, 73.7145);

        // Place order
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + food + "\",\"quantity\":1,\"replaceCart\":false}"))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyerA.token())
                        .header("Idempotency-Key", "regen-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addrId + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();

        // 1. Buyer B cannot regenerate Buyer A's delivery OTP -> 403 Forbidden
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerB.token()))
                .andExpect(status().isForbidden());

        // 2. Immediate regeneration by Buyer A fails due to 60s cooldown -> 429 TOO_MANY_REQUESTS
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("OTP_REGENERATION_COOLDOWN"));

        // 3. Simulate cooldown passing by advancing DB timestamp in test
        Order dbOrder = orderRepository.findById(orderId).orElseThrow();
        dbOrder.setDeliveryOtpLastGeneratedAt(Instant.now().minusSeconds(65));
        orderRepository.save(dbOrder);

        // First allowed regeneration succeeds
        MvcResult regen1Res = mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isOk())
                .andReturn();
        String regen1Otp = objectMapper.readTree(regen1Res.getResponse().getContentAsString()).path("deliveryOtp").asText();
        assertTrue(regen1Otp.matches("\\d{6}"));

        // 4. Exhaust max regenerations limit (5 regenerations)
        for (int i = 2; i <= 5; i++) {
            Order o = orderRepository.findById(orderId).orElseThrow();
            o.setDeliveryOtpLastGeneratedAt(Instant.now().minusSeconds(65));
            orderRepository.save(o);

            mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                            .header("Authorization", "Bearer " + buyerA.token()))
                    .andExpect(status().isOk());
        }

        // 6th regeneration attempt exceeds max regenerations limit -> 429 TOO_MANY_REQUESTS
        Order o6 = orderRepository.findById(orderId).orElseThrow();
        o6.setDeliveryOtpLastGeneratedAt(Instant.now().minusSeconds(65));
        orderRepository.save(o6);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/delivery-otp")
                        .header("Authorization", "Bearer " + buyerA.token()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("OTP_MAX_REGENERATIONS_EXCEEDED"));
    }

    @Test
    void concurrentDeliveryCompletionSafetyTest() throws Exception {
        String adminToken = seedAdminAndLogin("conc-admin-" + UUID.randomUUID() + "@test.com");
        String cityId = createCity(adminToken, "ConcCity-" + UUID.randomUUID().toString().substring(0, 6));

        UserSession buyer = registerAndLoginBuyer("conc-buyer-" + UUID.randomUUID() + "@test.com", "Conc Buyer");
        UserSession seller = registerApproveAndLoginSeller(adminToken, "conc-seller-" + UUID.randomUUID() + "@test.com", "Conc Seller");
        UserSession driver = registerApproveAndLoginDriver(adminToken, cityId, "conc-driver-" + UUID.randomUUID() + "@test.com", "Conc Driver", 24.5855, 73.7126);

        String rest = createApprovedOnlineRestaurant(adminToken, seller.token(), cityId, "Conc Kitchen", 24.5854, 73.7125);
        String food = addMenuItem(seller.token(), rest, "Conc Meal", 200.0);
        String addrId = createBuyerAddress(buyer.token(), cityId, "50 Conc St", 24.5875, 73.7145);

        // Place COD order
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + buyer.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodItemId\":\"" + food + "\",\"quantity\":1,\"replaceCart\":false}"))
                .andExpect(status().isOk());

        MvcResult orderRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + buyer.token())
                        .header("Idempotency-Key", "conc-idem-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addressId\":\"" + addrId + "\",\"paymentMethod\":\"COD\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode orderJson = objectMapper.readTree(orderRes.getResponse().getContentAsString());
        String orderId = orderJson.path("id").asText();
        String validOtp = orderJson.path("deliveryOtp").asText();
        double totalAmount = orderJson.path("totalAmount").asDouble();

        // Move order to OUT_FOR_DELIVERY
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/accept")
                        .header("Authorization", "Bearer " + seller.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedPrepMinutes\":10}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/seller/orders/" + orderId + "/ready")
                        .header("Authorization", "Bearer " + seller.token()))
                .andExpect(status().isOk());
        MvcResult offersRes = mockMvc.perform(get("/api/v1/delivery/assignments/offers")
                        .header("Authorization", "Bearer " + driver.token()))
                .andExpect(status().isOk())
                .andReturn();
        String assignmentId = objectMapper.readTree(offersRes.getResponse().getContentAsString()).get(0).path("id").asText();
        mockMvc.perform(post("/api/v1/delivery/assignments/" + assignmentId + "/accept")
                        .header("Authorization", "Bearer " + driver.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/pickup")
                        .header("Authorization", "Bearer " + driver.token()))
                .andExpect(status().isOk());

        // Prepare concurrent execution
        int numberOfThreads = 2;
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(numberOfThreads);
        ExecutorService executor = Executors.newFixedThreadPool(numberOfThreads);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        List<Exception> errors = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < numberOfThreads; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    MvcResult result = mockMvc.perform(post("/api/v1/delivery/orders/" + orderId + "/deliver")
                                    .header("Authorization", "Bearer " + driver.token())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"otp\":\"" + validOtp + "\",\"codCollectedAmount\":" + totalAmount + "}"))
                            .andReturn();
                    int status = result.getResponse().getStatus();
                    if (status == 200) {
                        successCount.incrementAndGet();
                    } else if (status == 409) {
                        conflictCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    errors.add(e);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        // Release threads simultaneously
        startLatch.countDown();
        assertTrue(doneLatch.await(10, TimeUnit.SECONDS));
        executor.shutdown();

        assertTrue(errors.isEmpty());
        assertEquals(1, successCount.get(), "Exactly one request must succeed with 200 OK");
        assertEquals(1, conflictCount.get(), "Concurrent second request must fail with 409 CONFLICT");

        // Verify DB persisted state
        Order finalOrder = orderRepository.findById(orderId).orElseThrow();
        assertEquals("DELIVERED", finalOrder.getStatus());
        assertNull(finalOrder.getDeliveryOtpHash());
        assertEquals("COLLECTED", finalOrder.getCodCollectionStatus());

        // Verify financial ledger integrity: exactly 1 set of ledger entries for this order
        List<FinancialLedgerEntry> ledgerEntries = ledgerRepository.findByOrderIdOrderByCreatedAtAsc(orderId);
        assertFalse(ledgerEntries.isEmpty());
        long deliveryFeeEntries = ledgerEntries.stream().filter(e -> "DELIVERY_EARNING".equals(e.getEntryType())).count();
        assertEquals(1L, deliveryFeeEntries, "Ledger entry must not be duplicated");
    }

    private record UserSession(String userId, String token) {}

    private String seedAdminAndLogin(String email) throws Exception {
        User admin = new User();
        admin.setName("Security Admin");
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

        return login(email, "AdminPass123!", "admin").token();
    }

    private UserSession registerAndLoginBuyer(String email, String name) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","email":"%s","password":"Password123!","role":"BUYER"}
                                """.formatted(name, email)))
                .andExpect(status().isOk());
        return login(email, "Password123!", "buyer");
    }

    private UserSession registerApproveAndLoginSeller(String adminToken, String email, String name) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","email":"%s","password":"Password123!","role":"SELLER","businessName":"%s Kitchen"}
                                """.formatted(name, email, name)))
                .andExpect(status().isOk())
                .andReturn();
        String uid = objectMapper.readTree(reg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/users/" + uid + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        return login(email, "Password123!", "seller");
    }

    private UserSession registerApproveAndLoginDriver(String adminToken, String cityId, String email, String name, double lat, double lng) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","email":"%s","password":"Password123!","role":"DELIVERY","cityId":"%s","vehicleType":"Bike"}
                                """.formatted(name, email, cityId)))
                .andExpect(status().isOk())
                .andReturn();
        String uid = objectMapper.readTree(reg.getResponse().getContentAsString()).path("user").path("id").asText();
        mockMvc.perform(post("/api/v1/admin/delivery-partners/" + uid + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        UserSession session = login(email, "Password123!", "delivery");
        mockMvc.perform(patch("/api/v1/delivery/status")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isOnline":true,"lat":%s,"lng":%s,"cityId":"%s"}
                                """.formatted(lat, lng, cityId)))
                .andExpect(status().isOk());
        return session;
    }

    private UserSession login(String email, String password, String appFlavor) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","appFlavor":"%s"}
                                """.formatted(email, password, appFlavor)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return new UserSession(json.path("user").path("id").asText(), json.path("accessToken").asText());
    }

    private String createCity(String adminToken, String cityName) throws Exception {
        MvcResult cityRes = mockMvc.perform(post("/api/v1/admin/cities")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","state":"Rajasthan","country":"India","centerLat":24.58,"centerLng":73.71,"isActive":true}
                                """.formatted(cityName)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(cityRes.getResponse().getContentAsString()).path("id").asText();
    }

    private String createApprovedOnlineRestaurant(String adminToken, String sellerToken, String cityId, String name, double lat, double lng) throws Exception {
        MvcResult restRes = mockMvc.perform(post("/api/v1/seller/restaurants")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","cityId":"%s","address":"1 Market St","lat":%s,"lng":%s}
                                """.formatted(name, cityId, lat, lng)))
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
        return restaurantId;
    }

    private String addMenuItem(String sellerToken, String restaurantId, String name, double price) throws Exception {
        MvcResult foodRes = mockMvc.perform(post("/api/v1/seller/restaurants/" + restaurantId + "/menu")
                        .header("Authorization", "Bearer " + sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","description":"Fresh","price":%s,"category":"Mains","isVeg":true,"isAvailable":true}
                                """.formatted(name, price)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(foodRes.getResponse().getContentAsString()).path("id").asText();
    }

    private String createBuyerAddress(String buyerToken, String cityId, String addressLine, double lat, double lng) throws Exception {
        MvcResult addrRes = mockMvc.perform(post("/api/v1/buyer/addresses")
                        .header("Authorization", "Bearer " + buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cityId":"%s","label":"Home","addressLine":"%s","lat":%s,"lng":%s,"isDefault":true}
                                """.formatted(cityId, addressLine, lat, lng)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(addrRes.getResponse().getContentAsString()).path("id").asText();
    }
}
