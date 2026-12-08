package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.OrderItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderRepository orderRepository;
    private final FoodItemRepository foodItemRepository;

    public OrderController(OrderRepository orderRepository, FoodItemRepository foodItemRepository) {
        this.orderRepository = orderRepository;
        this.foodItemRepository = foodItemRepository;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<Order> getAllOrders() {
        return orderRepository.findAll();
    }

    @GetMapping("/status/{status}")
    @PreAuthorize("hasAnyRole('DELIVERY', 'ADMIN')")
    public List<Order> getByStatus(@PathVariable String status) {
        return orderRepository.findByStatus(status);
    }

    @PostMapping
    @Transactional
    public Order placeOrder(@RequestBody Order order, Authentication auth) {
        order.setId(null);
        order.setUserId(auth.getName());
        order.setTimestamp(System.currentTimeMillis());
        order.setStatus("Pending");

        if (order.getItems() == null || order.getItems().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_ORDER", "Order must contain at least one item");
        }

        BigDecimal computedTotal = BigDecimal.ZERO;
        for (OrderItem oi : order.getItems()) {
            oi.setId(null);
            if (oi.getQuantity() == null || oi.getQuantity() <= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_QUANTITY", "Item quantity must be positive");
            }
            if (oi.getFoodItemId() != null && !oi.getFoodItemId().isBlank()) {
                FoodItem dbFood = foodItemRepository.findById(oi.getFoodItemId())
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND",
                                "Food item not found: " + oi.getFoodItemId()));
                oi.setName(dbFood.getName());
                oi.setPrice(dbFood.getPrice());
                oi.setImageUrl(dbFood.getImageUrl());
                oi.setSellerId(dbFood.getSellerId());
            }
            double unitPrice = oi.getPrice() != null ? oi.getPrice() : 0.0;
            computedTotal = computedTotal.add(BigDecimal.valueOf(unitPrice).multiply(BigDecimal.valueOf(oi.getQuantity())));
        }
        order.setTotalAmount(computedTotal.doubleValue());
        return orderRepository.save(order);
    }

    @GetMapping("/user/{userId}")
    @PreAuthorize("hasRole('ADMIN') or #userId == authentication.name")
    public List<Order> getOrdersByUser(@PathVariable String userId) {
        return orderRepository.findByUserId(userId);
    }

    @GetMapping("/seller/{sellerId}")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('SELLER') and #sellerId == authentication.name)")
    public List<Order> getOrdersBySeller(@PathVariable String sellerId) {
        return orderRepository.findByItemsSellerId(sellerId);
    }

    @GetMapping("/delivery/{driverId}")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('DELIVERY') and #driverId == authentication.name)")
    public List<Order> getOrdersByDriver(@PathVariable String driverId) {
        return orderRepository.findByDeliveryPersonId(driverId);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('BUYER', 'SELLER', 'DELIVERY', 'ADMIN')")
    public ResponseEntity<Order> updateStatus(@PathVariable String id,
                                              @RequestBody Map<String, String> body,
                                              Authentication auth) {
        return orderRepository.findById(id).map(order -> {
            String nextStatus = body.get("status");
            boolean isAdmin = hasRole(auth, "ROLE_ADMIN");
            boolean isOwnerBuyer = auth.getName().equals(order.getUserId());
            boolean isSellerForOrder = hasRole(auth, "ROLE_SELLER") && order.getItems() != null
                    && order.getItems().stream().anyMatch(i -> auth.getName().equals(i.getSellerId()));
            boolean isDelivery = hasRole(auth, "ROLE_DELIVERY");

            if (!isAdmin && !isOwnerBuyer && !isSellerForOrder && !isDelivery) {
                return ResponseEntity.status(403).<Order>build();
            }
            if (isOwnerBuyer && !isAdmin && !isSellerForOrder && !isDelivery
                    && !"Cancelled".equalsIgnoreCase(nextStatus)) {
                return ResponseEntity.status(403).<Order>build();
            }

            order.setStatus(nextStatus);
            if (body.containsKey("deliveryPersonId")) {
                String requestedDriver = body.get("deliveryPersonId");
                if (isAdmin || (isDelivery && auth.getName().equals(requestedDriver))) {
                    order.setDeliveryPersonId(requestedDriver);
                }
            }
            return ResponseEntity.ok(orderRepository.save(order));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteOrder(@PathVariable String id) {
        orderRepository.deleteById(id);
        return ResponseEntity.ok().build();
    }

    private boolean hasRole(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }
}
