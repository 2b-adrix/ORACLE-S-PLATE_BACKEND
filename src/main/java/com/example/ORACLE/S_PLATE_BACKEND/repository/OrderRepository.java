package com.example.ORACLE.S_PLATE_BACKEND.repository;

import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, String> {
    List<Order> findByUserId(String userId);
    List<Order> findByUserIdOrderByPlacedAtDescTimestampDesc(String userId);
    List<Order> findByDeliveryPersonId(String deliveryPersonId);
    List<Order> findByDeliveryPersonIdAndStatusIgnoreCase(String deliveryPersonId, String status);
    List<Order> findByStatus(String status);
    List<Order> findByStatusIgnoreCase(String status);
    Optional<Order> findByIdempotencyKeyAndUserId(String idempotencyKey, String userId);
    List<Order> findByRestaurantIdInOrderByPlacedAtDescTimestampDesc(Collection<String> restaurantIds);
    List<Order> findAllByOrderByPlacedAtDescTimestampDesc();

    @Query("SELECT o FROM Order o JOIN o.items i WHERE i.sellerId = :sellerId")
    List<Order> findByItemsSellerId(@Param("sellerId") String sellerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") String id);

    @Modifying
    @Query("UPDATE Order o SET o.deliveryOtpFailedAttempts = COALESCE(o.deliveryOtpFailedAttempts, 0) + 1 WHERE o.id = :id")
    void incrementFailedOtpAttempts(@Param("id") String id);

    @Modifying
    @Query("UPDATE Order o SET o.deliveryOtpFailedAttempts = 0 WHERE o.id = :id")
    void resetFailedOtpAttempts(@Param("id") String id);
}
