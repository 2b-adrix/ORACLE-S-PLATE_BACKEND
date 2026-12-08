package com.example.ORACLE.S_PLATE_BACKEND.payments.controller;

import com.example.ORACLE.S_PLATE_BACKEND.payments.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.payments.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentV1Controller {

    private final PaymentService paymentService;

    public PaymentV1Controller(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping("/config")
    public PaymentConfigDto getConfig() {
        return paymentService.getConfig();
    }

    @PostMapping("/razorpay/order")
    @PreAuthorize("hasRole('BUYER')")
    public RazorpayOrderResponse createRazorpayOrder(
            Authentication auth,
            @Valid @RequestBody CreateRazorpayOrderRequest request) {
        return paymentService.createRazorpayOrder(auth.getName(), request.orderId());
    }

    @PostMapping("/razorpay/verify")
    @PreAuthorize("hasRole('BUYER')")
    public PaymentStatusDto verifyRazorpayPayment(
            Authentication auth,
            @Valid @RequestBody VerifyRazorpayPaymentRequest request) {
        return paymentService.verifyRazorpayPayment(auth.getName(), request);
    }

    @GetMapping("/orders/{orderId}")
    public PaymentStatusDto getOrderPaymentStatus(
            Authentication auth,
            @PathVariable String orderId) {
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return paymentService.getOrderPaymentStatus(auth.getName(), isAdmin, orderId);
    }

    @PostMapping("/refunds")
    @PreAuthorize("hasRole('ADMIN')")
    public RefundDto initiateRefund(
            Authentication auth,
            @Valid @RequestBody RefundRequest request) {
        return paymentService.initiateRefund(auth.getName(), request);
    }
}
