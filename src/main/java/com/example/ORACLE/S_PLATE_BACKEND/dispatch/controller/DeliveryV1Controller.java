package com.example.ORACLE.S_PLATE_BACKEND.dispatch.controller;

import com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.service.DispatchService;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderDto;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/delivery")
@PreAuthorize("hasRole('DELIVERY')")
public class DeliveryV1Controller {

    private final DispatchService dispatchService;

    public DeliveryV1Controller(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @GetMapping("/profile")
    public DeliveryProfileDto getProfile(Authentication auth) {
        return dispatchService.getProfile(auth.getName());
    }

    @PatchMapping("/status")
    public DeliveryProfileDto updateStatus(@Valid @RequestBody DeliveryStatusUpdateRequest request,
                                           Authentication auth) {
        return dispatchService.updateStatus(auth.getName(), request);
    }

    @GetMapping("/assignments/offers")
    public List<DeliveryAssignmentDto> getOffers(Authentication auth) {
        return dispatchService.getOffers(auth.getName());
    }

    @GetMapping("/assignments/active")
    public List<DeliveryAssignmentDto> getActive(Authentication auth) {
        return dispatchService.getActiveAssignments(auth.getName());
    }

    @GetMapping("/assignments/history")
    public List<DeliveryAssignmentDto> getHistory(Authentication auth) {
        return dispatchService.getAssignmentHistory(auth.getName());
    }

    @PostMapping("/assignments/{assignmentId}/accept")
    public DeliveryAssignmentDto accept(@PathVariable String assignmentId, Authentication auth) {
        return dispatchService.acceptAssignment(auth.getName(), assignmentId);
    }

    @PostMapping("/assignments/{assignmentId}/reject")
    public ResponseEntity<Void> reject(@PathVariable String assignmentId, Authentication auth) {
        dispatchService.rejectAssignment(auth.getName(), assignmentId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/orders/{orderId}/pickup")
    public OrderDto confirmPickup(@PathVariable String orderId, Authentication auth) {
        return dispatchService.confirmPickup(auth.getName(), orderId);
    }

    @PostMapping("/orders/{orderId}/deliver")
    public OrderDto completeDelivery(@PathVariable String orderId,
                                     @RequestBody(required = false) DeliveryCompleteRequest request,
                                     Authentication auth) {
        return dispatchService.completeDelivery(auth.getName(), orderId, request);
    }

    @GetMapping("/earnings")
    public DeliveryEarningsDto getEarnings(Authentication auth) {
        return dispatchService.getEarnings(auth.getName());
    }
}
