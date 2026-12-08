package com.example.ORACLE.S_PLATE_BACKEND.dispatch;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeliveryAssignmentRepository extends JpaRepository<DeliveryAssignment, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM DeliveryAssignment a WHERE a.id = :id")
    Optional<DeliveryAssignment> findByIdForUpdate(String id);

    List<DeliveryAssignment> findByOrderIdOrderByAttemptNumberAsc(String orderId);

    Optional<DeliveryAssignment> findFirstByOrderIdAndStatus(String orderId, String status);

    List<DeliveryAssignment> findByOrderIdAndStatusIn(String orderId, Collection<String> statuses);

    List<DeliveryAssignment> findByDeliveryPartnerIdAndStatusOrderByOfferedAtDesc(String deliveryPartnerId, String status);

    List<DeliveryAssignment> findByDeliveryPartnerIdAndStatusInOrderByOfferedAtDesc(String deliveryPartnerId, Collection<String> statuses);

    boolean existsByDeliveryPartnerIdAndStatus(String deliveryPartnerId, String status);

    boolean existsByOrderIdAndStatus(String orderId, String status);

    List<DeliveryAssignment> findByStatusAndExpiresAtBefore(String status, Instant cutoff);
}
