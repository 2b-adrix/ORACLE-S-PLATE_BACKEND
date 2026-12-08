package com.example.ORACLE.S_PLATE_BACKEND.controller;

import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
@PreAuthorize("hasRole('ADMIN')")
public class AnalyticsController {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final FoodItemRepository foodItemRepository;

    public AnalyticsController(OrderRepository orderRepository,
                               UserRepository userRepository,
                               FoodItemRepository foodItemRepository) {
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.foodItemRepository = foodItemRepository;
    }

    @GetMapping
    public Map<String, Object> getAnalytics() {
        Map<String, Object> analytics = new HashMap<>();

        double totalRevenue = orderRepository.findAll().stream()
                .filter(o -> "Delivered".equalsIgnoreCase(o.getStatus()))
                .mapToDouble(o -> o.getTotalAmount() != null ? o.getTotalAmount() : 0.0)
                .sum();

        long totalOrders = orderRepository.count();
        long totalUsers = userRepository.count();
        long totalMenuItems = foodItemRepository.count();

        Map<String, Long> ordersByStatus = new HashMap<>();
        for (String status : new String[]{"Pending", "Preparing", "Ready for Pickup", "Out for Delivery", "Delivered"}) {
            ordersByStatus.put(status, (long) orderRepository.findByStatus(status).size());
        }

        analytics.put("totalRevenue", totalRevenue);
        analytics.put("totalOrders", totalOrders);
        analytics.put("totalUsers", totalUsers);
        analytics.put("totalMenuItems", totalMenuItems);
        analytics.put("ordersByStatus", ordersByStatus);

        return analytics;
    }
}
