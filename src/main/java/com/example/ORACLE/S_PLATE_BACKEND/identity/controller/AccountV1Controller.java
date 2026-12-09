package com.example.ORACLE.S_PLATE_BACKEND.identity.controller;

import com.example.ORACLE.S_PLATE_BACKEND.identity.dto.DeleteAccountRequest;
import com.example.ORACLE.S_PLATE_BACKEND.identity.service.AccountLifecycleService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/account")
public class AccountV1Controller {

    private final AccountLifecycleService accountLifecycleService;

    public AccountV1Controller(AccountLifecycleService accountLifecycleService) {
        this.accountLifecycleService = accountLifecycleService;
    }

    @PostMapping("/delete")
    public ResponseEntity<Map<String, String>> deleteAccount(@Valid @RequestBody DeleteAccountRequest request,
                                                             Authentication auth,
                                                             HttpServletRequest httpRequest) {
        accountLifecycleService.deleteAccount(auth.getName(), request, httpRequest.getRemoteAddr());
        return ResponseEntity.ok(Map.of(
                "message",
                "Your account has been permanently deleted and personal details have been anonymized."
        ));
    }
}
