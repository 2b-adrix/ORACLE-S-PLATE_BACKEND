package com.example.ORACLE.S_PLATE_BACKEND.identity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRoleRepository extends JpaRepository<UserRole, String> {
    List<UserRole> findByUserId(String userId);
    Optional<UserRole> findByUserIdAndRole(String userId, String role);
    List<UserRole> findByRoleAndApprovalStatus(String role, String approvalStatus);
    List<UserRole> findByRole(String role);
}
