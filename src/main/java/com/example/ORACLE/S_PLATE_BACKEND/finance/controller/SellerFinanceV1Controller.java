package com.example.ORACLE.S_PLATE_BACKEND.finance.controller;

import com.example.ORACLE.S_PLATE_BACKEND.finance.dto.FinanceSummaryDto;
import com.example.ORACLE.S_PLATE_BACKEND.finance.dto.FinancialLedgerEntryDto;
import com.example.ORACLE.S_PLATE_BACKEND.finance.dto.SellerSettlementDto;
import com.example.ORACLE.S_PLATE_BACKEND.finance.service.FinanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/seller/finance")
@PreAuthorize("hasRole('SELLER')")
public class SellerFinanceV1Controller {

    private final FinanceService financeService;

    public SellerFinanceV1Controller(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("/summary")
    public FinanceSummaryDto getSummary(
            Authentication auth,
            @RequestParam(required = false) String restaurantId) {
        return financeService.getSellerSummary(auth.getName(), restaurantId);
    }

    @GetMapping("/settlements")
    public List<SellerSettlementDto> listSettlements(Authentication auth) {
        return financeService.listSellerSettlements(auth.getName());
    }

    @GetMapping("/ledger")
    public List<FinancialLedgerEntryDto> listLedger(Authentication auth) {
        return financeService.listSellerLedger(auth.getName());
    }
}
