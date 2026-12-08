package com.example.ORACLE.S_PLATE_BACKEND.repository;

import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, String> {
    List<Order> findByUserId(String userId);
    List<Order> findByUserIdOrderByPlacedAtDescTimestampDesc(String userId);
    List<Order> findByDeliveryPersonId(String deliveryPersonId);
    List<Order> findByStatus(String status);
    Optional<Order> findByIdempotencyKeyAndUserId(String idempotencyKey, String userId);
    List<Order> findByRestaurantIdInOrderByPlacedAtDescTimestampDesc(Collection<String> restaurantIds);
    List<Order> findAllByOrderByPlacedAtDescTimestampDesc();

    @Query("SELECT o FROM Order o JOIN o.items i WHERE i.sellerId = :sellerId")
    List<Order> findByItemsSellerId(String sellerId);
}
