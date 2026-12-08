package com.example.ORACLE.S_PLATE_BACKEND.identity.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditLog;
import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditLogRepository;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.identity.RoleType;
import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.UserDto;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.UserAccountService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminIdentityV1Controller {

    private final UserAccountService userAccountService;
    private final AuditLogRepository auditLogRepository;

    public AdminIdentityV1Controller(UserAccountService userAccountService,
                                     AuditLogRepository auditLogRepository) {
        this.userAccountService = userAccountService;
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping("/users")
    public List<UserDto> listUsers(@RequestParam(required = false) String role,
                                   @RequestParam(required = false) String status) {
        return userAccountService.listUsers(role, status);
    }

    @PutMapping("/users/{userId}/status")
    public ResponseEntity<UserDto> updateUserStatus(@PathVariable String userId,
                                                    @RequestBody Map<String, String> body,
                                                    Authentication auth,
                                                    HttpServletRequest httpRequest) {
        String status = body.get("accountStatus");
        if (status == null || status.isBlank()) {
            status = body.get("status");
        }
        if (status == null || status.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_STATUS", "accountStatus is required");
        }
        return ResponseEntity.ok(userAccountService.updateAccountStatus(auth.getName(), userId, status, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/users/{userId}/roles/{role}/approve")
    public ResponseEntity<UserDto> approveRole(@PathVariable String userId,
                                               @PathVariable String role,
                                               Authentication auth,
                                               HttpServletRequest httpRequest) {
        RoleType roleType = RoleType.fromStringOrNull(role);
        if (roleType == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Invalid role");
        }
        return ResponseEntity.ok(userAccountService.approveRole(auth.getName(), userId, roleType, true, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/users/{userId}/roles/{role}/reject")
    public ResponseEntity<UserDto> rejectRole(@PathVariable String userId,
                                              @PathVariable String role,
                                              Authentication auth,
                                              HttpServletRequest httpRequest) {
        RoleType roleType = RoleType.fromStringOrNull(role);
        if (roleType == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Invalid role");
        }
        return ResponseEntity.ok(userAccountService.approveRole(auth.getName(), userId, roleType, false, httpRequest.getRemoteAddr()));
    }

    @GetMapping("/audit-logs")
    public List<AuditLog> getAuditLogs(@RequestParam(required = false) String action,
                                       @RequestParam(required = false) String targetType) {
        return auditLogRepository.findTop100ByOrderByCreatedAtDesc().stream()
                .filter(log -> action == null || action.isBlank() || action.equalsIgnoreCase(log.getAction()))
                .filter(log -> targetType == null || targetType.isBlank() || targetType.equalsIgnoreCase(log.getTargetType()))
                .toList();
    }
}
