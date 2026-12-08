package com.example.ORACLE.S_PLATE_BACKEND.tracking.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.DeliveryAssignment;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.DeliveryAssignmentRepository;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.DeliveryProfile;
import com.example.ORACLE.S_PLATE_BACKEND.identity.DeliveryProfileRepository;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatus;
import com.example.ORACLE.S_PLATE_BACKEND.realtime.RealtimeWebSocketHandler;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import com.example.ORACLE.S_PLATE_BACKEND.tracking.dto.DriverLocationResponse;
import com.example.ORACLE.S_PLATE_BACKEND.tracking.dto.DriverLocationUpdateRequest;
import com.example.ORACLE.S_PLATE_BACKEND.tracking.dto.OrderTrackingDto;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class TrackingService {

    private final DeliveryProfileRepository deliveryProfileRepository;
    private final DeliveryAssignmentRepository assignmentRepository;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final UserRepository userRepository;
    private final RealtimeWebSocketHandler webSocketHandler;

    public TrackingService(DeliveryProfileRepository deliveryProfileRepository,
                           DeliveryAssignmentRepository assignmentRepository,
                           OrderRepository orderRepository,
                           RestaurantRepository restaurantRepository,
                           UserRepository userRepository,
                           RealtimeWebSocketHandler webSocketHandler) {
        this.deliveryProfileRepository = deliveryProfileRepository;
        this.assignmentRepository = assignmentRepository;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.userRepository = userRepository;
        this.webSocketHandler = webSocketHandler;
    }

    @Transactional
    public DriverLocationResponse updateDriverLocation(String driverUserId, DriverLocationUpdateRequest request) {
        DeliveryProfile profile = deliveryProfileRepository.findById(driverUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_PROFILE_NOT_FOUND", "Delivery profile not found"));

        Instant now = Instant.now();
        profile.setCurrentLat(request.lat());
        profile.setCurrentLng(request.lng());
        profile.setLastLocationAt(now);
        deliveryProfileRepository.save(profile);

        List<DeliveryAssignment> active = assignmentRepository
                .findByDeliveryPartnerIdAndStatusOrderByOfferedAtDesc(driverUserId, "ACCEPTED");
        List<String> activeOrderIds = new ArrayList<>();

        for (DeliveryAssignment assignment : active) {
            orderRepository.findById(assignment.getOrderId()).ifPresent(order -> {
                activeOrderIds.add(order.getId());
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("orderId", order.getId());
                payload.put("deliveryPartnerId", driverUserId);
                payload.put("lat", request.lat());
                payload.put("lng", request.lng());
                if (request.heading() != null) payload.put("heading", request.heading());
                if (request.speedKmh() != null) payload.put("speedKmh", request.speedKmh());
                payload.put("updatedAt", now.toString());

                webSocketHandler.broadcastEvent(
                        UUID.randomUUID().toString(),
                        "DRIVER_LOCATION",
                        "ORDER",
                        order.getId(),
                        List.of(order.getUserId(), driverUserId),
                        List.of("ADMIN"),
                        payload
                );
            });
        }

        return new DriverLocationResponse(driverUserId, request.lat(), request.lng(), now, activeOrderIds);
    }

    public OrderTrackingDto getOrderTracking(String requesterId, boolean isAdmin, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        boolean isBuyer = requesterId.equals(order.getUserId());
        boolean isDriver = requesterId.equals(order.getDeliveryPersonId());
        boolean isSellerOwner = order.getRestaurantId() != null && restaurantRepository.findById(order.getRestaurantId())
                .map(r -> requesterId.equals(r.getOwnerUserId()))
                .orElse(false);

        if (!isAdmin && !isBuyer && !isDriver && !isSellerOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have access to track this order");
        }

        String restaurantName = order.getRestaurantId() != null
                ? restaurantRepository.findById(order.getRestaurantId()).map(Restaurant::getName).orElse("")
                : "";

        String driverName = null;
        String driverPhone = null;
        Double driverLat = null;
        Double driverLng = null;
        Instant driverUpdatedAt = null;

        if (order.getDeliveryPersonId() != null && !order.getDeliveryPersonId().isBlank()) {
            User driverUser = userRepository.findById(order.getDeliveryPersonId()).orElse(null);
            if (driverUser != null) {
                driverName = driverUser.getName();
                driverPhone = driverUser.getPhone();
            }
            DeliveryProfile driverProfile = deliveryProfileRepository.findById(order.getDeliveryPersonId()).orElse(null);
            if (driverProfile != null) {
                driverLat = driverProfile.getCurrentLat();
                driverLng = driverProfile.getCurrentLng();
                driverUpdatedAt = driverProfile.getLastLocationAt();
            }
        }

        boolean dispatchAlert = OrderStatus.READY_FOR_PICKUP.name().equalsIgnoreCase(order.getStatus())
                && (order.getDeliveryPersonId() == null || order.getDeliveryPersonId().isBlank())
                && assignmentRepository.findByOrderIdAndStatusIn(order.getId(), List.of("OFFERED", "ACCEPTED")).isEmpty();

        return new OrderTrackingDto(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                restaurantName,
                order.getPickupLat(),
                order.getPickupLng(),
                order.getDeliveryLat(),
                order.getDeliveryLng(),
                order.getDeliveryPersonId(),
                driverName,
                driverPhone,
                driverLat,
                driverLng,
                driverUpdatedAt,
                dispatchAlert
        );
    }
}
