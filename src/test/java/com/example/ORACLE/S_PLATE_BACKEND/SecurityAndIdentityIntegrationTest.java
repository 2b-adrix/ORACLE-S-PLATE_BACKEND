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
class SecurityAndIdentityIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void publicAdminSignupIsBlocked() throws Exception {
        String email = "rogue-admin-" + UUID.randomUUID() + "@test.com";
        String body = """
                {
                  "name": "Rogue Admin",
                  "email": "%s",
                  "password": "Password123",
                  "role": "ADMIN"
                }
                """.formatted(email);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ADMIN_SIGNUP_FORBIDDEN"));

        assertTrue(userRepository.findByEmail(email).isEmpty());
    }

    @Test
    void buyerRegisterLoginMeAndAdminBlock() throws Exception {
        String email = "buyer-" + UUID.randomUUID() + "@test.com";
        String registerBody = """
                {
                  "name": "Test Buyer",
                  "email": "%s",
                  "password": "Password123",
                  "role": "BUYER"
                }
                """.formatted(email);

        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.roles", hasItem("BUYER")))
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String accessToken = regJson.get("accessToken").asText();
        String buyerId = regJson.get("uid").asText();

        // /me never leaks password hash
        MvcResult meResult = mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.uid").value(buyerId))
                .andReturn();

        assertFalse(meResult.getResponse().getContentAsString().contains("password"));

        // Non-admin blocked from admin endpoints
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/analytics")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshTokenRotationReuseDetectionAndLogout() throws Exception {
        String email = "refresh-" + UUID.randomUUID() + "@test.com";
        String registerBody = """
                {
                  "name": "Refresh User",
                  "email": "%s",
                  "password": "Password123",
                  "role": "BUYER"
                }
                """.formatted(email);

        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String access1 = regJson.get("accessToken").asText();
        String refresh1 = regJson.get("refreshToken").asText();

        // Rotate refresh token
        MvcResult refreshRes = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh1 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();

        JsonNode refreshJson = objectMapper.readTree(refreshRes.getResponse().getContentAsString());
        String refresh2 = refreshJson.get("refreshToken").asText();
        assertNotEquals(refresh1, refresh2);

        // Reusing old refresh1 triggers reuse detection and revokes refresh2 as well
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh1 + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("TOKEN_REUSE_DETECTED"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh2 + "\"}"))
                .andExpect(status().isUnauthorized());

        // Login again and verify logout revokes refresh token
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\",\"role\":\"BUYER\"}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String access3 = loginJson.get("accessToken").asText();
        String refresh3 = loginJson.get("refreshToken").asText();

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + access3)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh3 + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh3 + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void pendingSellerBlockedUntilAdminApprovesAndMenuOwnershipEnforced() throws Exception {
        String adminEmail = "admin-" + UUID.randomUUID() + "@test.com";
        String adminToken = seedAdminAndLogin(adminEmail);

        // Register Seller A -> pending
        String sellerAEmail = "sellera-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerAReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Seller A",
                                  "email": "%s",
                                  "password": "Password123",
                                  "role": "SELLER"
                                }
                                """.formatted(sellerAEmail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.accessToken").value(""))
                .andReturn();

        String sellerAId = objectMapper.readTree(sellerAReg.getResponse().getContentAsString()).get("uid").asText();

        // Login blocked while pending
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + sellerAEmail + "\",\"password\":\"Password123\",\"role\":\"SELLER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ACCOUNT_PENDING_APPROVAL"));

        // Admin approves Seller A
        mockMvc.perform(post("/api/v1/admin/users/" + sellerAId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("approved"));

        // Seller A logs in
        MvcResult sellerALogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + sellerAEmail + "\",\"password\":\"Password123\",\"role\":\"SELLER\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String sellerAToken = objectMapper.readTree(sellerALogin.getResponse().getContentAsString()).get("accessToken").asText();

        // Seller A creates menu item
        MvcResult menuCreate = mockMvc.perform(post("/api/menu")
                        .header("Authorization", "Bearer " + sellerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Dal Baati\",\"description\":\"Authentic\",\"price\":180.0,\"category\":\"Rajasthani\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String foodId = objectMapper.readTree(menuCreate.getResponse().getContentAsString()).get("id").asText();

        // Seed & approve Seller B
        String sellerBEmail = "sellerb-" + UUID.randomUUID() + "@test.com";
        MvcResult sellerBReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Seller B",
                                  "email": "%s",
                                  "password": "Password123",
                                  "role": "SELLER"
                                }
                                """.formatted(sellerBEmail)))
                .andExpect(status().isOk())
                .andReturn();
        String sellerBId = objectMapper.readTree(sellerBReg.getResponse().getContentAsString()).get("uid").asText();

        mockMvc.perform(post("/api/v1/admin/users/" + sellerBId + "/roles/SELLER/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        MvcResult sellerBLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + sellerBEmail + "\",\"password\":\"Password123\",\"role\":\"SELLER\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String sellerBToken = objectMapper.readTree(sellerBLogin.getResponse().getContentAsString()).get("accessToken").asText();

        // Seller B cannot update or delete Seller A's item
        mockMvc.perform(delete("/api/menu/" + foodId)
                        .header("Authorization", "Bearer " + sellerBToken))
                .andExpect(status().isForbidden());

        // Audit logs recorded for admin actions
        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(2))));
    }

    private String seedAdminAndLogin(String adminEmail) throws Exception {
        User admin = new User();
        admin.setName("Platform Admin");
        admin.setEmail(adminEmail);
        admin.setPassword(passwordEncoder.encode("AdminPass123"));
        admin.setRole("admin");
        admin.setStatus("approved");
        admin.setAccountStatus(AccountStatus.ACTIVE.name());
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        User saved = userRepository.save(admin);

        UserRole role = new UserRole();
        role.setUserId(saved.getId());
        role.setRole("ADMIN");
        role.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
        role.setApprovedAt(Instant.now());
        userRoleRepository.save(role);

        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + adminEmail + "\",\"password\":\"AdminPass123\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
