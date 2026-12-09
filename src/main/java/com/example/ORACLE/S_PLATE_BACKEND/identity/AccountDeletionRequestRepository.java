package com.example.ORACLE.S_PLATE_BACKEND.identity;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccountDeletionRequestRepository extends JpaRepository<AccountDeletionRequest, String> {
    List<AccountDeletionRequest> findByUserIdOrderByRequestedAtDesc(String userId);
}
