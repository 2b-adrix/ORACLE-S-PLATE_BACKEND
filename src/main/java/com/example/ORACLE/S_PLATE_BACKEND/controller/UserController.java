package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleApprovalStatus;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleType;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRole;
import com.example.ORACLE.S_PLATE_BACKEND.identity.UserRoleRepository;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UpdateProfileRequest;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UserDto;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.AuthService;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.UserAccountService;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final UserAccountService userAccountService;
    private final AuditService auditService;

    public UserController(UserRepository userRepository,
                          UserRoleRepository userRoleRepository,
                          PasswordEncoder passwordEncoder,
                          AuthService authService,
                          UserAccountService userAccountService,
                          AuditService auditService) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
        this.userAccountService = userAccountService;
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserDto> getAllUsers() {
        return userRepository.findAll().stream()
                .map(authService::toUserDto)
                .toList();
    }

    @GetMapping("/pending-sellers")
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserDto> getPendingSellers() {
        return userAccountService.listUsers("SELLER", "PENDING");
    }

    @GetMapping("/delivery")
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserDto> getDeliveryUsers() {
        return userAccountService.listUsers("DELIVERY", null);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or #id == authentication.name")
    public ResponseEntity<UserDto> getUserById(@PathVariable String id) {
        return ResponseEntity.ok(userAccountService.getProfile(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or #id == authentication.name")
    public ResponseEntity<UserDto> updateUser(@PathVariable String id,
                                              @RequestBody Map<String, String> updates) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        if (updates.containsKey("name") && updates.get("name") != null && !updates.get("name").isBlank()) {
            user.setName(updates.get("name").trim());
        }
        if (updates.containsKey("profileImage") && updates.get("profileImage") != null) {
            user.setProfileImage(updates.get("profileImage").trim());
        }
        if (updates.containsKey("phone") && updates.get("phone") != null) {
            user.setPhone(updates.get("phone").trim());
        }
        if (updates.containsKey("password") && updates.get("password") != null && updates.get("password").length() >= 6) {
            user.setPassword(passwordEncoder.encode(updates.get("password")));
        }
        user.setUpdatedAt(Instant.now());
        return ResponseEntity.ok(authService.toUserDto(userRepository.save(user)));
    }

    @PutMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserDto> updateUserRole(@PathVariable String id,
                                                  @RequestBody Map<String, String> body,
                                                  Authentication auth,
                                                  HttpServletRequest httpRequest) {
        RoleType roleType = RoleType.fromStringOrNull(body.get("role"));
        if (roleType == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Invalid role");
        }
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        user.setRole(roleType.legacyName());
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);

        UserRole userRole = userRoleRepository.findByUserIdAndRole(id, roleType.name())
                .orElseGet(() -> {
                    UserRole ur = new UserRole();
                    ur.setUserId(id);
                    ur.setRole(roleType.name());
                    return ur;
                });
        userRole.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
        userRole.setApprovedBy(auth.getName());
        userRole.setApprovedAt(Instant.now());
        userRoleRepository.save(userRole);

        auditService.record(auth.getName(), "ADMIN", "UPDATE_USER_ROLE", "USER", id,
                "{\"role\":\"" + roleType.name() + "\"}", httpRequest.getRemoteAddr());
        return ResponseEntity.ok(authService.toUserDto(user));
    }

    @PutMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserDto> approveSeller(@PathVariable String id,
                                                 Authentication auth,
                                                 HttpServletRequest httpRequest) {
        return ResponseEntity.ok(userAccountService.approveRole(auth.getName(), id, RoleType.SELLER, true, httpRequest.getRemoteAddr()));
    }

    @PutMapping("/{id}/decline")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserDto> declineSeller(@PathVariable String id,
                                                 Authentication auth,
                                                 HttpServletRequest httpRequest) {
        return ResponseEntity.ok(userAccountService.approveRole(auth.getName(), id, RoleType.SELLER, false, httpRequest.getRemoteAddr()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteUser(@PathVariable String id,
                                        Authentication auth,
                                        HttpServletRequest httpRequest) {
        if (!userRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }
        userRepository.deleteById(id);
        auditService.record(auth.getName(), "ADMIN", "DELETE_USER", "USER", id, null, httpRequest.getRemoteAddr());
        return ResponseEntity.ok().build();
    }
}
