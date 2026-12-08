package com.example.ORACLE.S_PLATE_BACKEND.finance.controller;

import com.example.ORACLE.S_PLATE_BACKEND.finance.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.finance.service.FinanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/finance")
@PreAuthorize("hasRole('ADMIN')")
public class AdminFinanceV1Controller {

    private final FinanceService financeService;

    public AdminFinanceV1Controller(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("/summary")
    public FinanceSummaryDto getSummary() {
        return financeService.getAdminSummary();
    }

    @GetMapping("/ledger")
    public List<FinancialLedgerEntryDto> getLedger() {
        return financeService.listAllLedger();
    }

    @GetMapping("/settlements")
    public List<SellerSettlementDto> listSettlements() {
        return financeService.listAllSettlements();
    }

    @PostMapping("/settlements/generate")
    public List<SellerSettlementDto> generateSettlements(
            Authentication auth,
            @RequestBody(required = false) SettlementRunRequest request) {
        return financeService.generateSellerSettlements(auth.getName(), request);
    }

    @PostMapping("/settlements/{id}/settle")
    public SellerSettlementDto markSettled(
            Authentication auth,
            @PathVariable String id,
            @RequestBody(required = false) SettleActionRequest request) {
        return financeService.markSellerSettlementPaid(auth.getName(), id, request);
    }

    @GetMapping("/payouts")
    public List<DeliveryPayoutDto> listPayouts() {
        return financeService.listAllPayouts();
    }

    @PostMapping("/payouts/generate")
    public List<DeliveryPayoutDto> generatePayouts(
            Authentication auth,
            @RequestBody(required = false) SettlementRunRequest request) {
        return financeService.generateDeliveryPayouts(auth.getName(), request);
    }

    @PostMapping("/payouts/{id}/pay")
    public DeliveryPayoutDto markPaid(
            Authentication auth,
            @PathVariable String id,
            @RequestBody(required = false) SettleActionRequest request) {
        return financeService.markDeliveryPayoutPaid(auth.getName(), id, request);
    }
}
