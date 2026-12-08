package com.example.ORACLE.S_PLATE_BACKEND.orders.controller;

import com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto.AssignDriverRequest;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.service.DispatchService;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
public class AdminOrderV1Controller {

    private final OrderService orderService;
    private final DispatchService dispatchService;

    public AdminOrderV1Controller(OrderService orderService, DispatchService dispatchService) {
        this.orderService = orderService;
        this.dispatchService = dispatchService;
    }

    @GetMapping
    public List<OrderDto> listOrders(@RequestParam(required = false) String status,
                                     @RequestParam(required = false) String cityId) {
        return orderService.adminListOrders(status, cityId);
    }

    @PostMapping("/{orderId}/assign-driver")
    public OrderDto assignDriver(@PathVariable String orderId,
                                 @Valid @RequestBody AssignDriverRequest request,
                                 Authentication auth,
                                 HttpServletRequest httpRequest) {
        return dispatchService.adminAssignDriver(auth.getName(), orderId, request, httpRequest.getRemoteAddr());
    }

    @PostMapping("/{orderId}/cancel")
    public OrderDto cancelOrder(@PathVariable String orderId,
                                @RequestBody(required = false) Map<String, String> body,
                                Authentication auth,
                                HttpServletRequest httpRequest) {
        String reason = body != null ? body.get("reason") : null;
        return orderService.adminCancelOrder(auth.getName(), orderId, reason, httpRequest.getRemoteAddr());
    }
}
