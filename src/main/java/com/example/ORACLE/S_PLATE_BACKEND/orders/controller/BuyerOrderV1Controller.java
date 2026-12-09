package com.example.ORACLE.S_PLATE_BACKEND.orders.controller;

import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.CheckoutQuoteDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.CheckoutQuoteRequest;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.DeliveryOtpDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.PlaceOrderRequest;
import com.example.ORACLE.S_PLATE_BACKEND.orders.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class BuyerOrderV1Controller {

    private final OrderService orderService;

    public BuyerOrderV1Controller(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/checkout/quote")
    @PreAuthorize("hasRole('BUYER')")
    public CheckoutQuoteDto quote(@RequestBody(required = false) CheckoutQuoteRequest request,
                                  Authentication auth) {
        return orderService.quoteCheckout(auth.getName(), request);
    }

    @PostMapping("/orders")
    @PreAuthorize("hasRole('BUYER')")
    public ResponseEntity<OrderDto> placeOrder(@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                               @Valid @RequestBody PlaceOrderRequest request,
                                               Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderService.placeOrder(auth.getName(), idempotencyKey, request));
    }

    @GetMapping("/orders/my")
    @PreAuthorize("hasRole('BUYER')")
    public List<OrderDto> listMyOrders(Authentication auth) {
        return orderService.listBuyerOrders(auth.getName());
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize("isAuthenticated()")
    public OrderDto getOrder(@PathVariable String orderId, Authentication auth) {
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return orderService.getOrderDetails(auth.getName(), isAdmin, orderId);
    }

    @PostMapping("/orders/{orderId}/delivery-otp")
    @PreAuthorize("hasRole('BUYER')")
    public DeliveryOtpDto generateDeliveryOtp(@PathVariable String orderId, Authentication auth) {
        return orderService.issueBuyerDeliveryOtp(auth.getName(), orderId);
    }

    @PostMapping("/orders/{orderId}/cancel")
    @PreAuthorize("hasRole('BUYER')")
    public OrderDto cancelOrder(@PathVariable String orderId,
                                @RequestBody(required = false) Map<String, String> body,
                                Authentication auth) {
        String reason = body != null ? body.get("reason") : null;
        return orderService.cancelBuyerOrder(auth.getName(), orderId, reason);
    }
}
