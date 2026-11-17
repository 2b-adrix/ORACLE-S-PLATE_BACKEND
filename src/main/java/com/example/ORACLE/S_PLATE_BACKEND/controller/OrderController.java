package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    @Autowired
    private OrderRepository orderRepository;

    // Admin: get all orders
    @GetMapping
    public List<Order> getAllOrders() {
        return orderRepository.findAll();
    }

    // Filter by status (delivery driver: "Ready for Pickup", "Out for Delivery", etc.)
    @GetMapping("/status/{status}")
    public List<Order> getByStatus(@PathVariable String status) {
        return orderRepository.findByStatus(status);
    }

    // Buyer: place order
    @PostMapping
    public Order placeOrder(@RequestBody Order order, Authentication auth) {
        order.setTimestamp(System.currentTimeMillis());
        order.setStatus("Pending");
        if (order.getUserId() == null || order.getUserId().isEmpty()) {
            order.setUserId(auth.getName());
        }
        return orderRepository.save(order);
    }

    // Buyer: get own order history
    @GetMapping("/user/{userId}")
    public List<Order> getOrdersByUser(@PathVariable String userId) {
        return orderRepository.findByUserId(userId);
    }

    // Seller: get orders containing their items
    @GetMapping("/seller/{sellerId}")
    public List<Order> getOrdersBySeller(@PathVariable String sellerId) {
        return orderRepository.findByItemsSellerId(sellerId);
    }

    // Delivery: get orders assigned to driver
    @GetMapping("/delivery/{driverId}")
    public List<Order> getOrdersByDriver(@PathVariable String driverId) {
        return orderRepository.findByDeliveryPersonId(driverId);
    }

    // Update order status (seller/admin/driver)
    @PutMapping("/{id}/status")
    public ResponseEntity<Order> updateStatus(@PathVariable String id,
                                               @RequestBody Map<String, String> body) {
        return orderRepository.findById(id).map(order -> {
            order.setStatus(body.get("status"));
            if (body.containsKey("deliveryPersonId")) {
                order.setDeliveryPersonId(body.get("deliveryPersonId"));
            }
            return ResponseEntity.ok(orderRepository.save(order));
        }).orElse(ResponseEntity.notFound().build());
    }

    // Admin: delete order
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteOrder(@PathVariable String id) {
        orderRepository.deleteById(id);
        return ResponseEntity.ok().build();
    }
}
