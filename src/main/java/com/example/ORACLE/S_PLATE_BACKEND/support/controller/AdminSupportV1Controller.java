package com.example.ORACLE.S_PLATE_BACKEND.support.controller;

import com.example.ORACLE.S_PLATE_BACKEND.support.dto.SupportTicketDto;
import com.example.ORACLE.S_PLATE_BACKEND.support.dto.UpdateSupportTicketStatusRequest;
import com.example.ORACLE.S_PLATE_BACKEND.support.service.SupportService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/support/tickets")
@PreAuthorize("hasRole('ADMIN')")
public class AdminSupportV1Controller {

    private final SupportService supportService;

    public AdminSupportV1Controller(SupportService supportService) {
        this.supportService = supportService;
    }

    @GetMapping
    public List<SupportTicketDto> listTickets(@RequestParam(required = false) String status) {
        return supportService.adminListTickets(status);
    }

    @PatchMapping("/{ticketId}/status")
    public SupportTicketDto updateStatus(@PathVariable String ticketId,
                                         @Valid @RequestBody UpdateSupportTicketStatusRequest request,
                                         Authentication auth) {
        return supportService.adminUpdateStatus(auth.getName(), ticketId, request);
    }
}
