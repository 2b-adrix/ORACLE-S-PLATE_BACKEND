package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto.DeliveryCompleteRequest;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.service.DispatchService;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatus;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderTransitionRequest;
import com.example.ORACLE.S_PLATE_BACKEND.orders.service.OrderDtoMapper;
import com.example.ORACLE.S_PLATE_BACKEND.orders.service.OrderService;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final OrderService orderService;
    private final DispatchService dispatchService;
    private final OrderDtoMapper orderDtoMapper;

    public OrderController(OrderRepository orderRepository,
                           RestaurantRepository restaurantRepository,
                           OrderService orderService,
                           DispatchService dispatchService,
                           OrderDtoMapper orderDtoMapper) {
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.orderService = orderService;
        this.dispatchService = dispatchService;
        this.orderDtoMapper = orderDtoMapper;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<OrderDto> getAllOrders() {
        return orderRepository.findAll().stream()
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @GetMapping("/status/{status}")
    @PreAuthorize("hasAnyRole('DELIVERY', 'ADMIN')")
    @Transactional(readOnly = true)
    public List<OrderDto> getByStatus(@PathVariable String status, Authentication auth) {
        String normalized = normalizeStatus(status);
        if (normalized == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_STATUS", "Unsupported order status: " + status);
        }
        List<Order> orders = hasRole(auth, "ROLE_ADMIN")
                ? orderRepository.findByStatusIgnoreCase(normalized)
                // Delivery partners may only view orders legitimately assigned to them
                : orderRepository.findByDeliveryPersonIdAndStatusIgnoreCase(auth.getName(), normalized);
        return orders.stream()
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @PostMapping
    @PreAuthorize("hasRole('BUYER')")
    public ResponseEntity<OrderDto> placeOrder() {
        throw new ApiException(
                HttpStatus.GONE,
                "LEGACY_ENDPOINT_DISABLED",
                "Legacy raw order creation is disabled. Use POST /api/v1/orders."
        );
    }

    @GetMapping("/user/{userId}")
    @PreAuthorize("hasRole('ADMIN') or #userId == authentication.name")
    @Transactional(readOnly = true)
    public List<OrderDto> getOrdersByUser(@PathVariable String userId) {
        return orderRepository.findByUserId(userId).stream()
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @GetMapping("/seller/{sellerId}")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('SELLER') and #sellerId == authentication.name)")
    @Transactional(readOnly = true)
    public List<OrderDto> getOrdersBySeller(@PathVariable String sellerId) {
        List<String> restaurantIds = restaurantRepository.findByOwnerUserIdOrderByCreatedAtDesc(sellerId).stream()
                .map(Restaurant::getId)
                .toList();
        List<Order> orders = !restaurantIds.isEmpty()
                ? orderRepository.findByRestaurantIdInOrderByPlacedAtDescTimestampDesc(restaurantIds)
                : orderRepository.findByItemsSellerId(sellerId);
        return orders.stream()
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @GetMapping("/delivery/{driverId}")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('DELIVERY') and #driverId == authentication.name)")
    @Transactional(readOnly = true)
    public List<OrderDto> getOrdersByDriver(@PathVariable String driverId) {
        return orderRepository.findByDeliveryPersonId(driverId).stream()
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('BUYER', 'SELLER', 'DELIVERY', 'ADMIN')")
    @Transactional
    public ResponseEntity<OrderDto> updateStatus(@PathVariable String id,
                                                 @RequestBody Map<String, Object> body,
                                                 Authentication auth,
                                                 HttpServletRequest httpRequest) {
        if (body == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request body is required");
        }
        if (body.containsKey("deliveryPersonId") && body.get("deliveryPersonId") != null) {
            boolean isAdmin = hasRole(auth, "ROLE_ADMIN");
            if (!isAdmin) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "SELF_ASSIGNMENT_FORBIDDEN",
                        "Delivery partners cannot assign themselves or others to orders"
                );
            }
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "USE_V1_DISPATCH",
                    "Use POST /api/v1/admin/orders/{orderId}/assign-driver to assign a delivery partner"
            );
        }

        String rawStatus = body.get("status") != null ? body.get("status").toString() : null;
        String targetStatus = normalizeStatus(rawStatus);
        if (targetStatus == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_STATUS", "Invalid or missing order status");
        }

        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        boolean isAdmin = hasRole(auth, "ROLE_ADMIN");
        boolean isOwnerBuyer = hasRole(auth, "ROLE_BUYER") && auth.getName().equals(order.getUserId());
        boolean isSellerForOrder = hasRole(auth, "ROLE_SELLER") && isSellerOwner(auth.getName(), order);
        boolean isAssignedDelivery = hasRole(auth, "ROLE_DELIVERY") && auth.getName().equals(order.getDeliveryPersonId());

        if (!isAdmin && !isOwnerBuyer && !isSellerForOrder && !isAssignedDelivery) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You are not authorized to modify this order");
        }

        String reason = body.get("reason") != null ? body.get("reason").toString() : null;

        if (isAdmin && OrderStatus.CANCELLED.name().equals(targetStatus)) {
            return ResponseEntity.ok(orderService.adminCancelOrder(auth.getName(), id, reason, httpRequest.getRemoteAddr()));
        }

        if (isSellerForOrder) {
            switch (targetStatus) {
                case "ACCEPTED" -> {
                    return ResponseEntity.ok(orderService.sellerAcceptOrder(auth.getName(), id, new OrderTransitionRequest(null, null)));
                }
                case "REJECTED" -> {
                    return ResponseEntity.ok(orderService.sellerRejectOrder(auth.getName(), id, new OrderTransitionRequest(null, reason)));
                }
                case "PREPARING" -> {
                    return ResponseEntity.ok(orderService.sellerMarkPreparing(auth.getName(), id));
                }
                case "READY_FOR_PICKUP" -> {
                    return ResponseEntity.ok(orderService.sellerMarkReady(auth.getName(), id));
                }
                default -> {
                    if (!isAdmin && !isOwnerBuyer && !isAssignedDelivery) {
                        throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                                "Sellers cannot transition orders to " + targetStatus);
                    }
                }
            }
        }

        if (isAssignedDelivery) {
            if (OrderStatus.PICKED_UP.name().equals(targetStatus)
                    || OrderStatus.OUT_FOR_DELIVERY.name().equals(targetStatus)) {
                return ResponseEntity.ok(dispatchService.confirmPickup(auth.getName(), id));
            }
            if (OrderStatus.DELIVERED.name().equals(targetStatus)) {
                String otp = body.get("otp") != null ? body.get("otp").toString() : null;
                BigDecimal codAmount = null;
                if (body.get("codCollectedAmount") != null) {
                    try {
                        codAmount = new BigDecimal(body.get("codCollectedAmount").toString());
                    } catch (NumberFormatException ex) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_COD_AMOUNT", "Invalid codCollectedAmount");
                    }
                }
                return ResponseEntity.ok(dispatchService.completeDelivery(auth.getName(), id, new DeliveryCompleteRequest(otp, codAmount)));
            }
            if (!isAdmin && !isOwnerBuyer) {
                throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                        "Delivery partners cannot transition orders to " + targetStatus);
            }
        }

        if (isOwnerBuyer) {
            if (!OrderStatus.CANCELLED.name().equals(targetStatus)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Buyers can only cancel pending orders");
            }
            return ResponseEntity.ok(orderService.cancelBuyerOrder(auth.getName(), id, reason));
        }

        throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                "Unsupported status transition from " + order.getStatus() + " to " + targetStatus);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteOrder(@PathVariable String id) {
        orderRepository.deleteById(id);
        return ResponseEntity.ok().build();
    }

    private boolean isSellerOwner(String userId, Order order) {
        if (order.getRestaurantId() != null && !order.getRestaurantId().isBlank()) {
            return restaurantRepository.findById(order.getRestaurantId())
                    .map(r -> userId.equals(r.getOwnerUserId()))
                    .orElse(false);
        }
        return order.getItems() != null && order.getItems().stream()
                .anyMatch(i -> userId.equals(i.getSellerId()));
    }

    private String normalizeStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        if ("PENDING".equals(normalized)) {
            return OrderStatus.AWAITING_SELLER.name();
        }
        if ("COMPLETED".equals(normalized)) {
            return OrderStatus.DELIVERED.name();
        }
        OrderStatus parsed = OrderStatus.fromStringOrNull(normalized);
        return parsed != null ? parsed.name() : null;
    }

    private boolean hasRole(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }
}
