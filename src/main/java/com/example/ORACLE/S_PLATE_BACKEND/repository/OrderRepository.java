package com.example.ORACLE.S_PLATE_BACKEND.repository;

import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, String> {
    List<Order> findByUserId(String userId);
    List<Order> findByDeliveryPersonId(String deliveryPersonId);
    List<Order> findByStatus(String status);

    @Query("SELECT o FROM Order o JOIN o.items i WHERE i.sellerId = :sellerId")
    List<Order> findByItemsSellerId(String sellerId);
}
