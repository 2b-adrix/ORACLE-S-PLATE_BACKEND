package com.example.ORACLE.S_PLATE_BACKEND.dispatch.service;

import com.example.ORACLE.S_PLATE_BACKEND.cities.City;
import com.example.ORACLE.S_PLATE_BACKEND.cities.CityRepository;
import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.common.geo.GeoUtils;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.DeliveryAssignment;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.DeliveryAssignmentRepository;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.finance.DeliveryPayout;
import com.example.ORACLE.S_PLATE_BACKEND.finance.DeliveryPayoutRepository;
import com.example.ORACLE.S_PLATE_BACKEND.finance.service.FinanceService;
import com.example.ORACLE.S_PLATE_BACKEND.identity.*;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.OutboxService;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatus;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatusHistory;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatusHistoryRepository;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.OrderItemDto;
import com.example.ORACLE.S_PLATE_BACKEND.orders.service.DeliveryOtpService;
import com.example.ORACLE.S_PLATE_BACKEND.orders.service.OrderDtoMapper;
import com.example.ORACLE.S_PLATE_BACKEND.payments.Payment;
import com.example.ORACLE.S_PLATE_BACKEND.payments.PaymentRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DispatchService {

    private static final List<Integer> SEARCH_RADII_KM = List.of(5, 10, 15);
    private static final long OFFER_TTL_SECONDS = 45L;
    private static final BigDecimal DEFAULT_DRIVER_PAYOUT = new BigDecimal("35.00");

    private final DeliveryAssignmentRepository assignmentRepository;
    private final DeliveryProfileRepository deliveryProfileRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final RestaurantRepository restaurantRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final CityRepository cityRepository;
    private final PaymentRepository paymentRepository;
    private final AuditService auditService;
    private final OrderDtoMapper orderDtoMapper;
    private final OutboxService outboxService;
    private final FinanceService financeService;
    private final DeliveryPayoutRepository deliveryPayoutRepository;
    private final DeliveryOtpService deliveryOtpService;

    public DispatchService(DeliveryAssignmentRepository assignmentRepository,
                           DeliveryProfileRepository deliveryProfileRepository,
                           OrderRepository orderRepository,
                           OrderStatusHistoryRepository historyRepository,
                           RestaurantRepository restaurantRepository,
                           UserRepository userRepository,
                           UserRoleRepository userRoleRepository,
                           CityRepository cityRepository,
                           PaymentRepository paymentRepository,
                           AuditService auditService,
                           OrderDtoMapper orderDtoMapper,
                           OutboxService outboxService,
                           FinanceService financeService,
                           DeliveryPayoutRepository deliveryPayoutRepository,
                           DeliveryOtpService deliveryOtpService) {
        this.assignmentRepository = assignmentRepository;
        this.deliveryProfileRepository = deliveryProfileRepository;
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.restaurantRepository = restaurantRepository;
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.cityRepository = cityRepository;
        this.paymentRepository = paymentRepository;
        this.auditService = auditService;
        this.orderDtoMapper = orderDtoMapper;
        this.outboxService = outboxService;
        this.financeService = financeService;
        this.deliveryPayoutRepository = deliveryPayoutRepository;
        this.deliveryOtpService = deliveryOtpService;
    }

    @Transactional
    public Optional<DeliveryAssignmentDto> dispatchOrder(String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        if (!OrderStatus.READY_FOR_PICKUP.name().equalsIgnoreCase(order.getStatus())) {
            return Optional.empty();
        }
        if (order.getDeliveryPersonId() != null && !order.getDeliveryPersonId().isBlank()) {
            return Optional.empty();
        }
        if (!assignmentRepository.findByOrderIdAndStatusIn(orderId, List.of("OFFERED", "ACCEPTED")).isEmpty()) {
            return Optional.empty();
        }

        List<DeliveryAssignment> previousAttempts = assignmentRepository.findByOrderIdOrderByAttemptNumberAsc(orderId);
        Set<String> triedPartnerIds = previousAttempts.stream()
                .map(DeliveryAssignment::getDeliveryPartnerId)
                .collect(Collectors.toSet());
        int nextAttempt = previousAttempts.size() + 1;

        List<DeliveryProfile> onlineApproved = (order.getCityId() != null && !order.getCityId().isBlank())
                ? deliveryProfileRepository.findByCityIdAndIsOnlineTrueAndKycStatus(order.getCityId(), "APPROVED")
                : deliveryProfileRepository.findAll().stream()
                    .filter(p -> Boolean.TRUE.equals(p.getIsOnline()) && "APPROVED".equalsIgnoreCase(p.getKycStatus()))
                    .toList();

        double pickupLat = order.getPickupLat() != null ? order.getPickupLat() : 25.0488;
        double pickupLng = order.getPickupLng() != null ? order.getPickupLng() : 74.6226;

        record Candidate(DeliveryProfile profile, double distanceKm) {}
        List<Candidate> candidates = new ArrayList<>();
        for (DeliveryProfile profile : onlineApproved) {
            if (triedPartnerIds.contains(profile.getUserId())) {
                continue;
            }
            if (assignmentRepository.existsByDeliveryPartnerIdAndStatus(profile.getUserId(), "ACCEPTED")) {
                continue;
            }
            double distKm = (profile.getCurrentLat() != null && profile.getCurrentLng() != null)
                    ? GeoUtils.haversineKm(pickupLat, pickupLng, profile.getCurrentLat(), profile.getCurrentLng())
                    : 0.5;
            candidates.add(new Candidate(profile, distKm));
        }

        candidates.sort(Comparator.comparingDouble(Candidate::distanceKm));

        for (Integer radiusKm : SEARCH_RADII_KM) {
            Optional<Candidate> withinRadius = candidates.stream()
                    .filter(c -> c.distanceKm() <= radiusKm)
                    .findFirst();
            if (withinRadius.isPresent()) {
                Candidate chosen = withinRadius.get();
                DeliveryAssignment offer = new DeliveryAssignment();
                offer.setOrderId(orderId);
                offer.setDeliveryPartnerId(chosen.profile().getUserId());
                offer.setAttemptNumber(nextAttempt);
                offer.setDistanceKm(BigDecimal.valueOf(chosen.distanceKm()).setScale(2, RoundingMode.HALF_UP));
                offer.setSearchRadiusKm(radiusKm);
                offer.setStatus("OFFERED");
                offer.setOfferedAt(Instant.now());
                offer.setExpiresAt(Instant.now().plusSeconds(OFFER_TTL_SECONDS));
                DeliveryAssignment saved = assignmentRepository.save(offer);
                DeliveryAssignmentDto dto = toAssignmentDto(saved, order);
                outboxService.publish(
                        "DELIVERY_ASSIGNMENT",
                        saved.getId(),
                        "DELIVERY_OFFERED",
                        List.of(chosen.profile().getUserId()),
                        List.of(),
                        "New Delivery Offer",
                        "Pickup from " + (dto.restaurantName().isBlank() ? "Restaurant" : dto.restaurantName())
                                + " (" + saved.getDistanceKm() + " km)",
                        Map.of(
                                "assignmentId", saved.getId(),
                                "orderId", orderId,
                                "orderNumber", order.getOrderNumber() != null ? order.getOrderNumber() : ""
                        )
                );
                return Optional.of(dto);
            }
        }

        outboxService.publish(
                "ORDER",
                orderId,
                "DISPATCH_ALERT",
                List.of(order.getUserId()),
                List.of("ADMIN"),
                "Dispatch Alert",
                "No delivery partner available for order " + order.getOrderNumber() + ". Manual assignment needed.",
                Map.of(
                        "orderId", orderId,
                        "orderNumber", order.getOrderNumber() != null ? order.getOrderNumber() : "",
                        "dispatchAlert", true
                )
        );
        return Optional.empty();
    }

    @Scheduled(fixedDelay = 15000)
    @Transactional
    public void sweepExpiredOffers() {
        List<DeliveryAssignment> expired = assignmentRepository.findByStatusAndExpiresAtBefore("OFFERED", Instant.now());
        if (expired.isEmpty()) {
            return;
        }
        Set<String> orderIdsToRedispatch = new LinkedHashSet<>();
        for (DeliveryAssignment assignment : expired) {
            assignment.setStatus("TIMED_OUT");
            assignment.setRespondedAt(Instant.now());
            assignmentRepository.save(assignment);
            orderIdsToRedispatch.add(assignment.getOrderId());
        }
        for (String orderId : orderIdsToRedispatch) {
            orderRepository.findById(orderId).ifPresent(order -> {
                if (OrderStatus.READY_FOR_PICKUP.name().equalsIgnoreCase(order.getStatus())
                        && (order.getDeliveryPersonId() == null || order.getDeliveryPersonId().isBlank())) {
                    dispatchOrder(orderId);
                }
            });
        }
    }

    public DeliveryProfileDto getProfile(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        DeliveryProfile profile = deliveryProfileRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_PROFILE_NOT_FOUND", "Delivery profile not found"));
        String cityName = profile.getCityId() != null
                ? cityRepository.findById(profile.getCityId()).map(City::getName).orElse("")
                : "";
        return toProfileDto(user, profile, cityName);
    }

    @Transactional
    public DeliveryProfileDto updateStatus(String userId, DeliveryStatusUpdateRequest request) {
        DeliveryProfile profile = deliveryProfileRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_PROFILE_NOT_FOUND", "Delivery profile not found"));
        if (Boolean.TRUE.equals(request.isOnline()) && !"APPROVED".equalsIgnoreCase(profile.getKycStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "DELIVERY_KYC_PENDING",
                    "Delivery partner KYC must be approved by admin before going online");
        }
        profile.setIsOnline(request.isOnline());
        if (request.lat() != null && request.lng() != null) {
            profile.setCurrentLat(request.lat());
            profile.setCurrentLng(request.lng());
            profile.setLastLocationAt(Instant.now());
        }
        if (request.cityId() != null && !request.cityId().isBlank()) {
            cityRepository.findById(request.cityId().trim())
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CITY_NOT_FOUND", "City not found"));
            profile.setCityId(request.cityId().trim());
        }
        deliveryProfileRepository.save(profile);
        if (Boolean.TRUE.equals(profile.getIsOnline())) {
            dispatchPendingReadyOrdersForDriver(profile);
        }
        return getProfile(userId);
    }

    private void dispatchPendingReadyOrdersForDriver(DeliveryProfile profile) {
        if (profile == null
                || !Boolean.TRUE.equals(profile.getIsOnline())
                || !"APPROVED".equalsIgnoreCase(profile.getKycStatus())) {
            return;
        }
        if (assignmentRepository.existsByDeliveryPartnerIdAndStatus(profile.getUserId(), "ACCEPTED")) {
            return;
        }
        List<Order> waitingOrders = orderRepository.findByStatusIgnoreCase(OrderStatus.READY_FOR_PICKUP.name())
                .stream()
                .filter(o -> o.getDeliveryPersonId() == null || o.getDeliveryPersonId().isBlank())
                .filter(o -> o.getCityId() == null || o.getCityId().isBlank()
                        || (profile.getCityId() != null && profile.getCityId().equals(o.getCityId())))
                .sorted(Comparator.comparing(Order::getPlacedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (Order waitingOrder : waitingOrders) {
            Optional<DeliveryAssignmentDto> offer = dispatchOrder(waitingOrder.getId());
            if (offer.isPresent() && profile.getUserId().equals(offer.get().deliveryPartnerId())) {
                break;
            }
        }
    }

    @Transactional
    public List<DeliveryAssignmentDto> getOffers(String driverUserId) {
        sweepExpiredOffers();
        Instant now = Instant.now();
        return assignmentRepository.findByDeliveryPartnerIdAndStatusOrderByOfferedAtDesc(driverUserId, "OFFERED")
                .stream()
                .filter(a -> a.getExpiresAt() == null || a.getExpiresAt().isAfter(now))
                .map(a -> orderRepository.findById(a.getOrderId()).map(o -> toAssignmentDto(a, o)).orElse(null))
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DeliveryAssignmentDto> getActiveAssignments(String driverUserId) {
        return assignmentRepository.findByDeliveryPartnerIdAndStatusOrderByOfferedAtDesc(driverUserId, "ACCEPTED")
                .stream()
                .map(a -> orderRepository.findById(a.getOrderId()).map(o -> toAssignmentDto(a, o)).orElse(null))
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DeliveryAssignmentDto> getAssignmentHistory(String driverUserId) {
        return assignmentRepository.findByDeliveryPartnerIdAndStatusOrderByOfferedAtDesc(driverUserId, "COMPLETED")
                .stream()
                .map(a -> orderRepository.findById(a.getOrderId()).map(o -> toAssignmentDto(a, o)).orElse(null))
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional
    public DeliveryAssignmentDto acceptAssignment(String driverUserId, String assignmentId) {
        DeliveryAssignment assignment = assignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ASSIGNMENT_NOT_FOUND", "Assignment not found"));

        if (!driverUserId.equals(assignment.getDeliveryPartnerId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "This offer was not sent to you");
        }
        if (!"OFFERED".equalsIgnoreCase(assignment.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "ASSIGNMENT_NO_LONGER_OFFERED",
                    "This delivery offer is already " + assignment.getStatus());
        }
        if (assignment.getExpiresAt() != null && !assignment.getExpiresAt().isAfter(Instant.now())) {
            assignment.setStatus("TIMED_OUT");
            assignment.setRespondedAt(Instant.now());
            assignmentRepository.save(assignment);
            throw new ApiException(HttpStatus.CONFLICT, "ASSIGNMENT_EXPIRED", "This delivery offer has expired");
        }
        if (assignmentRepository.existsByDeliveryPartnerIdAndStatus(driverUserId, "ACCEPTED")) {
            throw new ApiException(HttpStatus.CONFLICT, "DRIVER_BUSY", "Complete your current active delivery first");
        }
        if (assignmentRepository.existsByOrderIdAndStatus(assignment.getOrderId(), "ACCEPTED")) {
            throw new ApiException(HttpStatus.CONFLICT, "ASSIGNMENT_ALREADY_TAKEN",
                    "Another delivery partner has already accepted this order");
        }

        Order order = orderRepository.findById(assignment.getOrderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (order.getDeliveryPersonId() != null && !order.getDeliveryPersonId().isBlank()) {
            throw new ApiException(HttpStatus.CONFLICT, "ASSIGNMENT_ALREADY_TAKEN",
                    "Order already has an assigned delivery partner");
        }

        try {
            assignment.setStatus("ACCEPTED");
            assignment.setRespondedAt(Instant.now());
            assignmentRepository.saveAndFlush(assignment);
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "ASSIGNMENT_ALREADY_TAKEN",
                    "Another delivery partner has already accepted this order");
        }

        order.setDeliveryPersonId(driverUserId);
        orderRepository.save(order);

        outboxService.publish(
                "ORDER",
                order.getId(),
                "DELIVERY_ACCEPTED",
                targetsForOrder(order, driverUserId),
                List.of("ADMIN"),
                "Delivery Partner Assigned",
                "A rider has accepted order " + order.getOrderNumber(),
                Map.of(
                        "orderId", order.getId(),
                        "deliveryPartnerId", driverUserId,
                        "status", order.getStatus()
                )
        );

        return toAssignmentDto(assignment, order);
    }

    @Transactional
    public void rejectAssignment(String driverUserId, String assignmentId) {
        DeliveryAssignment assignment = assignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ASSIGNMENT_NOT_FOUND", "Assignment not found"));
        if (!driverUserId.equals(assignment.getDeliveryPartnerId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "This offer was not sent to you");
        }
        if (!"OFFERED".equalsIgnoreCase(assignment.getStatus())) {
            return;
        }
        assignment.setStatus("REJECTED");
        assignment.setRespondedAt(Instant.now());
        assignmentRepository.save(assignment);

        dispatchOrder(assignment.getOrderId());
    }

    @Transactional
    public OrderDto confirmPickup(String driverUserId, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (!driverUserId.equals(order.getDeliveryPersonId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You are not assigned to this order");
        }
        if (!OrderStatus.READY_FOR_PICKUP.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Order cannot be picked up from status " + order.getStatus());
        }

        order.setStatus(OrderStatus.OUT_FOR_DELIVERY.name());
        Order saved = orderRepository.save(order);

        recordHistory(orderId, OrderStatus.READY_FOR_PICKUP.name(), OrderStatus.PICKED_UP.name(),
                driverUserId, "DELIVERY", "Picked up from restaurant");
        recordHistory(orderId, OrderStatus.PICKED_UP.name(), OrderStatus.OUT_FOR_DELIVERY.name(),
                driverUserId, "DELIVERY", "Out for delivery");

        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_PICKED_UP",
                targetsForOrder(saved, driverUserId),
                List.of("ADMIN"),
                "Order Picked Up",
                "Rider picked up order " + saved.getOrderNumber() + " and is on the way",
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );

        return orderDtoMapper.toDto(saved);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public OrderDto completeDelivery(String driverUserId, String orderId, DeliveryCompleteRequest request) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseGet(() -> orderRepository.findById(orderId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found")));
        if (!driverUserId.equals(order.getDeliveryPersonId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You are not assigned to this order");
        }
        if (!OrderStatus.PICKED_UP.name().equalsIgnoreCase(order.getStatus())
                && !OrderStatus.OUT_FOR_DELIVERY.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Order cannot be delivered from status " + order.getStatus());
        }

        try {
            deliveryOtpService.verifyOtpOrThrow(
                    order,
                    request != null ? request.otp() : null
            );
        } catch (ApiException ex) {
            orderRepository.save(order);
            throw ex;
        }

        BigDecimal orderTotal = BigDecimal.valueOf(order.getTotalAmount() != null ? order.getTotalAmount() : 0.0)
                .setScale(2, RoundingMode.HALF_UP);
        if ("COD".equalsIgnoreCase(order.getPaymentMethod())) {
            BigDecimal collected = request != null ? request.codCollectedAmount() : null;
            if (collected == null || collected.compareTo(orderTotal) < 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "COD_AMOUNT_REQUIRED",
                        "Collected COD cash amount must be at least " + orderTotal);
            }
            order.setCodCollectionStatus("COLLECTED");
            order.setPaymentStatus("PAID");
            paymentRepository.findByOrderId(orderId).ifPresent(payment -> {
                payment.setStatus("CAPTURED");
                payment.setCodCollectedAt(Instant.now());
                payment.setCodCollectedBy(driverUserId);
                payment.setUpdatedAt(Instant.now());
                paymentRepository.save(payment);
            });
        }

        String previousStatus = order.getStatus();
        order.setStatus(OrderStatus.DELIVERED.name());
        order.setDeliveredAt(Instant.now());
        order.setDeliveryOtpHash(null);
        order.setDeliveryOtpCreatedAt(null);
        order.setDeliveryOtpFailedAttempts(0);
        Order saved = orderRepository.save(order);

        assignmentRepository.findFirstByOrderIdAndStatus(orderId, "ACCEPTED").ifPresent(assignment -> {
            assignment.setStatus("COMPLETED");
            assignment.setCompletedAt(Instant.now());
            assignmentRepository.save(assignment);
        });

        deliveryProfileRepository.findById(driverUserId).ifPresent(profile -> {
            profile.setTotalDeliveries((profile.getTotalDeliveries() != null ? profile.getTotalDeliveries() : 0) + 1);
            deliveryProfileRepository.save(profile);
        });

        recordHistory(orderId, previousStatus, OrderStatus.DELIVERED.name(),
                driverUserId, "DELIVERY", "Order delivered to customer");

        financeService.recordOrderDeliveryLedger(saved, driverUserId);

        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_DELIVERED",
                targetsForOrder(saved, driverUserId),
                List.of("ADMIN"),
                "Order Delivered",
                "Order " + saved.getOrderNumber() + " was delivered",
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );

        deliveryProfileRepository.findById(driverUserId).ifPresent(this::dispatchPendingReadyOrdersForDriver);

        return orderDtoMapper.toDto(saved);
    }

    public DeliveryEarningsDto getEarnings(String driverUserId) {
        List<DeliveryAssignment> completed = assignmentRepository
                .findByDeliveryPartnerIdAndStatusOrderByOfferedAtDesc(driverUserId, "COMPLETED");
        BigDecimal grossEarnings = BigDecimal.ZERO;
        BigDecimal codCollected = BigDecimal.ZERO;
        for (DeliveryAssignment a : completed) {
            Order order = orderRepository.findById(a.getOrderId()).orElse(null);
            BigDecimal fee = (order != null && order.getDeliveryFee() != null && order.getDeliveryFee().compareTo(BigDecimal.ZERO) > 0)
                    ? order.getDeliveryFee()
                    : DEFAULT_DRIVER_PAYOUT;
            grossEarnings = grossEarnings.add(fee);
            if (order != null && "COD".equalsIgnoreCase(order.getPaymentMethod())
                    && "COLLECTED".equalsIgnoreCase(order.getCodCollectionStatus())
                    && order.getTotalAmount() != null) {
                codCollected = codCollected.add(BigDecimal.valueOf(order.getTotalAmount()));
            }
        }
        BigDecimal paidOut = deliveryPayoutRepository.findByDeliveryUserIdOrderByCreatedAtDesc(driverUserId).stream()
                .filter(p -> "PAID".equalsIgnoreCase(p.getStatus()))
                .map(DeliveryPayout::getGrossEarnings)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal pendingPayout = grossEarnings.subtract(paidOut).max(BigDecimal.ZERO);

        return new DeliveryEarningsDto(
                completed.size(),
                grossEarnings.setScale(2, RoundingMode.HALF_UP),
                codCollected.setScale(2, RoundingMode.HALF_UP),
                pendingPayout.setScale(2, RoundingMode.HALF_UP)
        );
    }

    public List<DeliveryProfileDto> adminListPartners(String status, String cityId) {
        Map<String, String> cityNames = cityRepository.findAll().stream()
                .collect(Collectors.toMap(City::getId, City::getName, (a, b) -> a));
        Map<String, User> users = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        return deliveryProfileRepository.findAll().stream()
                .filter(p -> status == null || status.isBlank() || status.equalsIgnoreCase(p.getKycStatus()))
                .filter(p -> cityId == null || cityId.isBlank() || cityId.equals(p.getCityId()))
                .map(p -> {
                    User u = users.get(p.getUserId());
                    return u != null ? toProfileDto(u, p, cityNames.getOrDefault(p.getCityId(), "")) : null;
                })
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional
    public DeliveryProfileDto adminApprovePartner(String adminId, String partnerUserId, String ipAddress) {
        DeliveryProfile profile = deliveryProfileRepository.findById(partnerUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_PROFILE_NOT_FOUND", "Delivery partner not found"));
        profile.setKycStatus("APPROVED");
        deliveryProfileRepository.save(profile);

        userRoleRepository.findByUserIdAndRole(partnerUserId, RoleType.DELIVERY.name()).ifPresent(role -> {
            role.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
            role.setApprovedBy(adminId);
            role.setApprovedAt(Instant.now());
            userRoleRepository.save(role);
        });
        userRepository.findById(partnerUserId).ifPresent(user -> {
            if ("delivery".equalsIgnoreCase(user.getRole())) {
                user.setStatus("approved");
                user.setUpdatedAt(Instant.now());
                userRepository.save(user);
            }
        });

        auditService.record(adminId, "ADMIN", "APPROVE_DELIVERY_PARTNER", "DELIVERY_PROFILE", partnerUserId,
                "{\"kycStatus\":\"APPROVED\"}", ipAddress);
        return getProfile(partnerUserId);
    }

    @Transactional
    public OrderDto adminAssignDriver(String adminId, String orderId, AssignDriverRequest request, String ipAddress) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        if (OrderStatus.DELIVERED.name().equalsIgnoreCase(order.getStatus())
                || OrderStatus.CANCELLED.name().equalsIgnoreCase(order.getStatus())
                || OrderStatus.REJECTED.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "ORDER_NOT_ASSIGNABLE",
                    "Cannot assign driver to order in status " + order.getStatus());
        }

        DeliveryProfile driver = deliveryProfileRepository.findById(request.deliveryPartnerId().trim())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DELIVERY_PROFILE_NOT_FOUND", "Delivery partner not found"));
        if (!"APPROVED".equalsIgnoreCase(driver.getKycStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DELIVERY_KYC_PENDING", "Delivery partner is not KYC approved");
        }

        List<DeliveryAssignment> existing = assignmentRepository.findByOrderIdAndStatusIn(orderId, List.of("OFFERED", "ACCEPTED"));
        for (DeliveryAssignment a : existing) {
            a.setStatus("REASSIGNED");
            a.setRespondedAt(Instant.now());
        }
        assignmentRepository.saveAll(existing);
        assignmentRepository.flush();

        int nextAttempt = assignmentRepository.findByOrderIdOrderByAttemptNumberAsc(orderId).size() + 1;
        DeliveryAssignment manual = new DeliveryAssignment();
        manual.setOrderId(orderId);
        manual.setDeliveryPartnerId(driver.getUserId());
        manual.setAttemptNumber(nextAttempt);
        manual.setStatus("ACCEPTED");
        manual.setOfferedAt(Instant.now());
        manual.setRespondedAt(Instant.now());
        manual.setAssignedByAdminId(adminId);
        if (order.getPickupLat() != null && order.getPickupLng() != null
                && driver.getCurrentLat() != null && driver.getCurrentLng() != null) {
            double dist = GeoUtils.haversineKm(order.getPickupLat(), order.getPickupLng(), driver.getCurrentLat(), driver.getCurrentLng());
            manual.setDistanceKm(BigDecimal.valueOf(dist).setScale(2, RoundingMode.HALF_UP));
        }
        assignmentRepository.save(manual);

        order.setDeliveryPersonId(driver.getUserId());
        Order saved = orderRepository.save(order);

        recordHistory(orderId, order.getStatus(), order.getStatus(), adminId, "ADMIN",
                "Manually assigned delivery partner " + driver.getUserId()
                        + (request.reason() != null ? " (" + request.reason() + ")" : ""));
        auditService.record(adminId, "ADMIN", "ASSIGN_DRIVER", "ORDER", orderId,
                "{\"deliveryPartnerId\":\"" + driver.getUserId() + "\"}", ipAddress);

        outboxService.publish(
                "ORDER",
                saved.getId(),
                "DELIVERY_ACCEPTED",
                targetsForOrder(saved, driver.getUserId()),
                List.of("ADMIN"),
                "Delivery Partner Assigned",
                "Admin assigned a rider to order " + saved.getOrderNumber(),
                Map.of(
                        "orderId", saved.getId(),
                        "deliveryPartnerId", driver.getUserId(),
                        "status", saved.getStatus()
                )
        );

        return orderDtoMapper.toDto(saved);
    }

    private List<String> targetsForOrder(Order order, String driverUserId) {
        List<String> targets = new ArrayList<>();
        if (order.getUserId() != null) targets.add(order.getUserId());
        if (driverUserId != null) targets.add(driverUserId);
        if (order.getRestaurantId() != null) {
            restaurantRepository.findById(order.getRestaurantId())
                    .map(Restaurant::getOwnerUserId)
                    .ifPresent(targets::add);
        }
        return targets;
    }

    private void recordHistory(String orderId, String fromStatus, String toStatus,
                               String actorUserId, String actorRole, String note) {
        OrderStatusHistory h = new OrderStatusHistory();
        h.setOrderId(orderId);
        h.setFromStatus(fromStatus);
        h.setToStatus(toStatus);
        h.setActorUserId(actorUserId);
        h.setActorRole(actorRole);
        h.setNote(note);
        historyRepository.save(h);
    }

    private DeliveryProfileDto toProfileDto(User u, DeliveryProfile p, String cityName) {
        return new DeliveryProfileDto(
                u.getId(),
                u.getName(),
                u.getEmail(),
                u.getPhone(),
                p.getPartnerCode(),
                p.getCityId(),
                cityName,
                p.getVehicleType(),
                p.getVehicleNumber(),
                p.getLicenseNumber(),
                p.getKycStatus(),
                p.getIsOnline(),
                p.getCurrentLat(),
                p.getCurrentLng(),
                p.getLastLocationAt(),
                p.getRating(),
                p.getTotalDeliveries()
        );
    }

    private DeliveryAssignmentDto toAssignmentDto(DeliveryAssignment a, Order order) {
        Restaurant rest = order.getRestaurantId() != null
                ? restaurantRepository.findById(order.getRestaurantId()).orElse(null)
                : null;
        BigDecimal total = BigDecimal.valueOf(order.getTotalAmount() != null ? order.getTotalAmount() : 0.0)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal payout = (order.getDeliveryFee() != null && order.getDeliveryFee().compareTo(BigDecimal.ZERO) > 0)
                ? order.getDeliveryFee()
                : DEFAULT_DRIVER_PAYOUT;
        List<OrderItemDto> items = order.getItems() == null ? List.of() : order.getItems().stream()
                .map(orderDtoMapper::toItemDto)
                .toList();

        return new DeliveryAssignmentDto(
                a.getId(),
                order.getId(),
                order.getOrderNumber(),
                order.getRestaurantId(),
                rest != null ? rest.getName() : "",
                rest != null ? rest.getAddress() : "",
                order.getPickupLat(),
                order.getPickupLng(),
                order.getAddress(),
                order.getDeliveryLat(),
                order.getDeliveryLng(),
                order.getUserName(),
                order.getPaymentMethod(),
                total,
                order.getStatus(),
                a.getDeliveryPartnerId(),
                a.getAttemptNumber(),
                a.getDistanceKm(),
                a.getSearchRadiusKm(),
                a.getStatus(),
                a.getOfferedAt(),
                a.getExpiresAt(),
                a.getRespondedAt(),
                a.getCompletedAt(),
                a.getAssignedByAdminId(),
                payout,
                items
        );
    }
}
