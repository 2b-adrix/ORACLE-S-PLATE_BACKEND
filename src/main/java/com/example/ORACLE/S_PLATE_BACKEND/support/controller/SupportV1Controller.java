package com.example.ORACLE.S_PLATE_BACKEND.support.controller;

import com.example.ORACLE.S_PLATE_BACKEND.support.dto.CreateSupportTicketRequest;
import com.example.ORACLE.S_PLATE_BACKEND.support.dto.SupportTicketDto;
import com.example.ORACLE.S_PLATE_BACKEND.support.service.SupportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/support/tickets")
@PreAuthorize("isAuthenticated()")
public class SupportV1Controller {

    private final SupportService supportService;

    public SupportV1Controller(SupportService supportService) {
        this.supportService = supportService;
    }

    @PostMapping
    public ResponseEntity<SupportTicketDto> createTicket(@Valid @RequestBody CreateSupportTicketRequest request,
                                                         Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(supportService.createTicket(auth.getName(), request));
    }

    @GetMapping("/my")
    public List<SupportTicketDto> myTickets(Authentication auth) {
        return supportService.listMyTickets(auth.getName());
    }
}
