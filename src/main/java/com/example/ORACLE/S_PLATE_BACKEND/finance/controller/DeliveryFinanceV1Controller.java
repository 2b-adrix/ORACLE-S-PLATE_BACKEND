package com.example.ORACLE.S_PLATE_BACKEND.finance.controller;

import com.example.ORACLE.S_PLATE_BACKEND.finance.dto.DeliveryPayoutDto;
import com.example.ORACLE.S_PLATE_BACKEND.finance.dto.FinancialLedgerEntryDto;
import com.example.ORACLE.S_PLATE_BACKEND.finance.service.FinanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/delivery/finance")
@PreAuthorize("hasRole('DELIVERY')")
public class DeliveryFinanceV1Controller {

    private final FinanceService financeService;

    public DeliveryFinanceV1Controller(FinanceService financeService) {
        this.financeService = financeService;
    }

    @GetMapping("/payouts")
    public List<DeliveryPayoutDto> listPayouts(Authentication auth) {
        return financeService.listDeliveryPayouts(auth.getName());
    }

    @GetMapping("/ledger")
    public List<FinancialLedgerEntryDto> listLedger(Authentication auth) {
        return financeService.listDeliveryLedger(auth.getName());
    }
}
