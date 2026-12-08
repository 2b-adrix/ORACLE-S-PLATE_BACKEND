package com.example.ORACLE.S_PLATE_BACKEND.orders.controller;

import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderTransitionRequest;
import com.example.ORACLE.S_PLATE_BACKEND.orders.service.OrderService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/seller/orders")
@PreAuthorize("hasRole('SELLER')")
public class SellerOrderV1Controller {

    private final OrderService orderService;

    public SellerOrderV1Controller(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public List<OrderDto> listOrders(@RequestParam(required = false) String restaurantId,
                                     @RequestParam(required = false) String status,
                                     Authentication auth) {
        return orderService.listSellerOrders(auth.getName(), restaurantId, status);
    }

    @PostMapping("/{orderId}/accept")
    public OrderDto accept(@PathVariable String orderId,
                           @RequestBody(required = false) OrderTransitionRequest request,
                           Authentication auth) {
        return orderService.sellerAcceptOrder(auth.getName(), orderId, request);
    }

    @PostMapping("/{orderId}/reject")
    public OrderDto reject(@PathVariable String orderId,
                           @RequestBody(required = false) OrderTransitionRequest request,
                           Authentication auth) {
        return orderService.sellerRejectOrder(auth.getName(), orderId, request);
    }

    @PostMapping("/{orderId}/preparing")
    public OrderDto markPreparing(@PathVariable String orderId, Authentication auth) {
        return orderService.sellerMarkPreparing(auth.getName(), orderId);
    }

    @PostMapping("/{orderId}/ready")
    public OrderDto markReady(@PathVariable String orderId, Authentication auth) {
        return orderService.sellerMarkReady(auth.getName(), orderId);
    }
}
