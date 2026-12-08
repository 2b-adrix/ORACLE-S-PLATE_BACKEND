package com.example.ORACLE.S_PLATE_BACKEND.tracking.controller;

import com.example.ORACLE.S_PLATE_BACKEND.tracking.dto.DriverLocationResponse;
import com.example.ORACLE.S_PLATE_BACKEND.tracking.dto.DriverLocationUpdateRequest;
import com.example.ORACLE.S_PLATE_BACKEND.tracking.dto.OrderTrackingDto;
import com.example.ORACLE.S_PLATE_BACKEND.tracking.service.TrackingService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tracking")
public class TrackingV1Controller {

    private final TrackingService trackingService;

    public TrackingV1Controller(TrackingService trackingService) {
        this.trackingService = trackingService;
    }

    @PostMapping("/location")
    @PreAuthorize("hasRole('DELIVERY')")
    public ResponseEntity<DriverLocationResponse> updateDriverLocation(
            Authentication auth,
            @Valid @RequestBody DriverLocationUpdateRequest request) {
        return ResponseEntity.ok(trackingService.updateDriverLocation(auth.getName(), request));
    }

    @GetMapping("/orders/{orderId}")
    public ResponseEntity<OrderTrackingDto> getOrderTracking(
            Authentication auth,
            @PathVariable String orderId) {
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equalsIgnoreCase(a.getAuthority()));
        return ResponseEntity.ok(trackingService.getOrderTracking(auth.getName(), isAdmin, orderId));
    }
}
