package com.example.ORACLE.S_PLATE_BACKEND.orders.service;

import com.example.ORACLE.S_PLATE_BACKEND.dispatch.DeliveryAssignmentRepository;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.OrderItem;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatus;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatusHistory;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatusHistoryRepository;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderItemDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderStatusHistoryDto;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Component
public class OrderDtoMapper {

    private final RestaurantRepository restaurantRepository;
    private final UserRepository userRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final DeliveryAssignmentRepository assignmentRepository;

    public OrderDtoMapper(RestaurantRepository restaurantRepository,
                          UserRepository userRepository,
                          OrderStatusHistoryRepository historyRepository,
                          DeliveryAssignmentRepository assignmentRepository) {
        this.restaurantRepository = restaurantRepository;
        this.userRepository = userRepository;
        this.historyRepository = historyRepository;
        this.assignmentRepository = assignmentRepository;
    }

    public OrderDto toDto(Order order) {
        return toDtoWithOtp(order, null);
    }

    public OrderDto toDtoWithOtp(Order order, String rawDeliveryOtp) {
        String restaurantName = order.getRestaurantId() != null
                ? restaurantRepository.findById(order.getRestaurantId()).map(Restaurant::getName).orElse("")
                : "";
        String driverName = order.getDeliveryPersonId() != null
                ? userRepository.findById(order.getDeliveryPersonId()).map(User::getName).orElse(null)
                : null;

        List<OrderItemDto> items = order.getItems() == null ? List.of() : order.getItems().stream()
                .map(this::toItemDto)
                .toList();

        List<OrderStatusHistoryDto> timeline = historyRepository.findByOrderIdOrderByCreatedAtAsc(order.getId())
                .stream()
                .map(this::toHistoryDto)
                .toList();

        boolean dispatchAlert = OrderStatus.READY_FOR_PICKUP.name().equalsIgnoreCase(order.getStatus())
                && (order.getDeliveryPersonId() == null || order.getDeliveryPersonId().isBlank())
                && assignmentRepository.findByOrderIdAndStatusIn(order.getId(), List.of("OFFERED", "ACCEPTED")).isEmpty();

        BigDecimal total = order.getTotalAmount() != null
                ? BigDecimal.valueOf(order.getTotalAmount()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        return new OrderDto(
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                order.getUserName(),
                order.getRestaurantId(),
                restaurantName,
                order.getCityId(),
                order.getAddress(),
                order.getDeliveryLat(),
                order.getDeliveryLng(),
                order.getPickupLat(),
                order.getPickupLng(),
                order.getPaymentMethod(),
                order.getPaymentStatus(),
                order.getCodCollectionStatus(),
                order.getStatus(),
                order.getItemSubtotal() != null ? order.getItemSubtotal() : total,
                order.getTaxAmount() != null ? order.getTaxAmount() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                order.getDeliveryFee() != null ? order.getDeliveryFee() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                total,
                order.getDeliveryPersonId(),
                driverName,
                order.getEstimatedPrepMinutes(),
                order.getRejectionReason(),
                dispatchAlert,
                order.getPlacedAt(),
                order.getDeliveredAt(),
                order.getTimestamp(),
                items,
                timeline,
                rawDeliveryOtp
        );
    }

    public OrderItemDto toItemDto(OrderItem item) {
        BigDecimal unit = item.getUnitPriceSnapshot() != null
                ? item.getUnitPriceSnapshot()
                : BigDecimal.valueOf(item.getPrice() != null ? item.getPrice() : 0.0).setScale(2, RoundingMode.HALF_UP);
        int qty = item.getQuantity() != null ? item.getQuantity() : 0;
        BigDecimal line = item.getLineTotal() != null
                ? item.getLineTotal()
                : unit.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
        return new OrderItemDto(
                item.getId(),
                item.getFoodItemId(),
                item.getRestaurantId(),
                item.getName(),
                qty,
                unit,
                line,
                item.getImageUrl()
        );
    }

    private OrderStatusHistoryDto toHistoryDto(OrderStatusHistory h) {
        return new OrderStatusHistoryDto(
                h.getId(),
                h.getFromStatus(),
                h.getToStatus(),
                h.getActorUserId(),
                h.getActorRole(),
                h.getNote(),
                h.getCreatedAt()
        );
    }
}
