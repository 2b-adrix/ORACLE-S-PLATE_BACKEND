package com.example.ORACLE.S_PLATE_BACKEND.finance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface FinancialLedgerRepository extends JpaRepository<FinancialLedgerEntry, String> {
    boolean existsByOrderIdAndEntryType(String orderId, String entryType);
    List<FinancialLedgerEntry> findByOrderIdOrderByCreatedAtAsc(String orderId);
    List<FinancialLedgerEntry> findByBeneficiaryTypeAndBeneficiaryIdOrderByCreatedAtDesc(
            String beneficiaryType, String beneficiaryId);
    List<FinancialLedgerEntry> findByBeneficiaryTypeAndBeneficiaryIdAndCreatedAtBetweenOrderByCreatedAtAsc(
            String beneficiaryType, String beneficiaryId, Instant start, Instant end);
    List<FinancialLedgerEntry> findTop200ByOrderByCreatedAtDesc();
    List<FinancialLedgerEntry> findByCreatedAtBetweenOrderByCreatedAtAsc(Instant start, Instant end);
}
