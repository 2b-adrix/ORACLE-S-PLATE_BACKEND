package com.example.ORACLE.S_PLATE_BACKEND.dispatch.controller;

import com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto.DeliveryProfileDto;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.service.DispatchService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/delivery-partners")
@PreAuthorize("hasRole('ADMIN')")
public class AdminDeliveryV1Controller {

    private final DispatchService dispatchService;

    public AdminDeliveryV1Controller(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @GetMapping
    public List<DeliveryProfileDto> listPartners(@RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String cityId) {
        return dispatchService.adminListPartners(status, cityId);
    }

    @PostMapping("/{userId}/approve")
    public DeliveryProfileDto approve(@PathVariable String userId,
                                      Authentication auth,
                                      HttpServletRequest httpRequest) {
        return dispatchService.adminApprovePartner(auth.getName(), userId, httpRequest.getRemoteAddr());
    }
}
