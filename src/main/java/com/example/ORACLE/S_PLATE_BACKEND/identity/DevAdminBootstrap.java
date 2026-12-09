package com.example.ORACLE.S_PLATE_BACKEND.identity;

import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Component
@Profile("dev")
public class DevAdminBootstrap implements CommandLineRunner {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final AdminProfileRepository adminProfileRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${dev.admin.email:admin-demo@oraclesplate.com}")
    private String adminEmail;

    @Value("${dev.admin.password:OracleDemo!2026}")
    private String adminPassword;

    public DevAdminBootstrap(UserRepository userRepository,
                             UserRoleRepository userRoleRepository,
                             AdminProfileRepository adminProfileRepository,
                             PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.adminProfileRepository = adminProfileRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.findByEmail(adminEmail).isPresent()) {
            return;
        }
        User admin = new User();
        admin.setName("Oracle Demo Admin");
        admin.setEmail(adminEmail);
        admin.setPassword(passwordEncoder.encode(adminPassword));
        admin.setRole("admin");
        admin.setStatus("approved");
        admin.setAccountStatus(AccountStatus.ACTIVE.name());
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        User saved = userRepository.save(admin);

        UserRole role = new UserRole();
        role.setUserId(saved.getId());
        role.setRole(RoleType.ADMIN.name());
        role.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
        role.setApprovedAt(Instant.now());
        userRoleRepository.save(role);

        AdminProfile profile = new AdminProfile();
        profile.setUserId(saved.getId());
        profile.setAdminLevel("OPS_ADMIN");
        profile.setCreatedAt(Instant.now());
        adminProfileRepository.save(profile);
    }
}
