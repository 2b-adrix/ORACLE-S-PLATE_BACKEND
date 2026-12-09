package com.example.ORACLE.S_PLATE_BACKEND.orders.service;

import com.example.ORACLE.S_PLATE_BACKEND.buyer.BuyerAddress;
import com.example.ORACLE.S_PLATE_BACKEND.buyer.service.BuyerAddressService;
import com.example.ORACLE.S_PLATE_BACKEND.cart.Cart;
import com.example.ORACLE.S_PLATE_BACKEND.cart.CartRepository;
import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.common.geo.GeoUtils;
import com.example.ORACLE.S_PLATE_BACKEND.dispatch.service.DispatchService;
import com.example.ORACLE.S_PLATE_BACKEND.entity.*;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.OutboxService;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatus;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatusHistory;
import com.example.ORACLE.S_PLATE_BACKEND.orders.OrderStatusHistoryRepository;
import com.example.ORACLE.S_PLATE_BACKEND.orders.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.payments.Payment;
import com.example.ORACLE.S_PLATE_BACKEND.payments.PaymentRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.*;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.service.RestaurantService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

@Service
public class OrderService {

    private static final BigDecimal TAX_RATE = new BigDecimal("0.05");
    private static final BigDecimal BASE_DELIVERY_FEE = new BigDecimal("25.00");
    private static final BigDecimal EXTRA_PER_KM_FEE = new BigDecimal("8.00");

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final FoodItemRepository foodItemRepository;
    private final RestaurantRepository restaurantRepository;
    private final RestaurantService restaurantService;
    private final UserRepository userRepository;
    private final BuyerAddressService addressService;
    private final PaymentRepository paymentRepository;
    private final DispatchService dispatchService;
    private final OrderDtoMapper orderDtoMapper;
    private final AuditService auditService;
    private final OutboxService outboxService;
    private final DeliveryOtpService deliveryOtpService;

    public OrderService(OrderRepository orderRepository,
                        OrderStatusHistoryRepository historyRepository,
                        CartRepository cartRepository,
                        CartItemRepository cartItemRepository,
                        FoodItemRepository foodItemRepository,
                        RestaurantRepository restaurantRepository,
                        RestaurantService restaurantService,
                        UserRepository userRepository,
                        BuyerAddressService addressService,
                        PaymentRepository paymentRepository,
                        DispatchService dispatchService,
                        OrderDtoMapper orderDtoMapper,
                        AuditService auditService,
                        OutboxService outboxService,
                        DeliveryOtpService deliveryOtpService) {
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.foodItemRepository = foodItemRepository;
        this.restaurantRepository = restaurantRepository;
        this.restaurantService = restaurantService;
        this.userRepository = userRepository;
        this.addressService = addressService;
        this.paymentRepository = paymentRepository;
        this.dispatchService = dispatchService;
        this.orderDtoMapper = orderDtoMapper;
        this.auditService = auditService;
        this.outboxService = outboxService;
        this.deliveryOtpService = deliveryOtpService;
    }

    public CheckoutQuoteDto quoteCheckout(String buyerId, CheckoutQuoteRequest request) {
        CartComputation comp = computeFromCart(buyerId,
                request != null ? request.addressId() : null,
                request != null ? request.deliveryLat() : null,
                request != null ? request.deliveryLng() : null);

        return new CheckoutQuoteDto(
                comp.restaurant().getId(),
                comp.restaurant().getName(),
                comp.totalQuantity(),
                comp.itemSubtotal(),
                comp.taxAmount(),
                comp.discountAmount(),
                comp.deliveryFee(),
                comp.totalAmount(),
                comp.distanceKm()
        );
    }

    @Transactional
    public OrderDto placeOrder(String buyerId, String idempotencyKey, PlaceOrderRequest request) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<Order> existing = orderRepository.findByIdempotencyKeyAndUserId(idempotencyKey.trim(), buyerId);
            if (existing.isPresent()) {
                return orderDtoMapper.toDto(existing.get());
            }
        }

        String paymentMethod = request.paymentMethod() != null
                ? request.paymentMethod().trim().toUpperCase(Locale.ROOT)
                : "COD";
        if (!"COD".equals(paymentMethod) && !"RAZORPAY".equals(paymentMethod)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_PAYMENT_METHOD",
                    "Supported payment methods are COD and RAZORPAY");
        }

        User buyer = userRepository.findById(buyerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        CartComputation comp = computeFromCart(buyerId, request.addressId(), request.deliveryLat(), request.deliveryLng());
        Restaurant restaurant = comp.restaurant();

        String addressText = comp.resolvedAddressText();
        if (addressText == null || addressText.isBlank()) {
            addressText = request.addressLine() != null ? request.addressLine().trim() : "";
        }
        if (addressText.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_ADDRESS", "Delivery address is required");
        }

        Order order = new Order();
        order.setUserId(buyerId);
        order.setUserName(buyer.getName());
        order.setRestaurantId(restaurant.getId());
        order.setCityId(restaurant.getCityId());
        order.setOrderNumber(generateOrderNumber());
        order.setIdempotencyKey(idempotencyKey != null && !idempotencyKey.isBlank() ? idempotencyKey.trim() : UUID.randomUUID().toString());
        order.setAddress(addressText);
        order.setDeliveryLat(comp.deliveryLat());
        order.setDeliveryLng(comp.deliveryLng());
        order.setPickupLat(restaurant.getLat());
        order.setPickupLng(restaurant.getLng());
        order.setPaymentMethod(paymentMethod);
        order.setPaymentStatus("COD".equals(paymentMethod) ? "COD_PENDING" : "PENDING");
        order.setCodCollectionStatus("COD".equals(paymentMethod) ? "PENDING" : null);
        order.setStatus(OrderStatus.AWAITING_SELLER.name());
        order.setItemSubtotal(comp.itemSubtotal());
        order.setTaxAmount(comp.taxAmount());
        order.setDiscountAmount(comp.discountAmount());
        order.setDeliveryFee(comp.deliveryFee());
        order.setTotalAmount(comp.totalAmount().doubleValue());
        order.setPlacedAt(Instant.now());
        order.setTimestamp(System.currentTimeMillis());
        Instant now = Instant.now();
        String rawDeliveryOtp = deliveryOtpService.generateOtp();
        order.setDeliveryOtpHash(deliveryOtpService.hashOtp(rawDeliveryOtp));
        order.setDeliveryOtpCreatedAt(now);
        order.setDeliveryOtpLastGeneratedAt(now);
        order.setDeliveryOtpFailedAttempts(0);
        order.setDeliveryOtpRegenerationCount(0);

        List<OrderItem> orderItems = new ArrayList<>();
        for (CartLine line : comp.lines()) {
            OrderItem oi = new OrderItem();
            oi.setFoodItemId(line.food().getId());
            oi.setRestaurantId(restaurant.getId());
            oi.setSellerId(restaurant.getOwnerUserId());
            oi.setName(line.food().getName());
            oi.setImageUrl(line.food().getImageUrl());
            oi.setQuantity(line.quantity());
            oi.setPrice(line.unitPrice().doubleValue());
            oi.setUnitPriceSnapshot(line.unitPrice());
            oi.setLineTotal(line.lineTotal());
            orderItems.add(oi);
        }
        order.setItems(orderItems);

        Order savedOrder = orderRepository.save(order);

        recordHistory(savedOrder.getId(), OrderStatus.PLACED.name(), OrderStatus.AWAITING_SELLER.name(),
                buyerId, "BUYER", request.note() != null && !request.note().isBlank() ? request.note().trim() : "Order placed");

        Payment payment = new Payment();
        payment.setOrderId(savedOrder.getId());
        payment.setProvider(paymentMethod);
        payment.setAmount(comp.totalAmount());
        payment.setCurrency("INR");
        payment.setStatus("PENDING");
        paymentRepository.save(payment);

        // Clear buyer cart atomically
        cartItemRepository.deleteByUserId(buyerId);
        cartRepository.findByUserId(buyerId).ifPresent(cart -> {
            cart.setRestaurantId(null);
            cart.setUpdatedAt(Instant.now());
            cartRepository.save(cart);
        });

        outboxService.publish(
                "ORDER",
                savedOrder.getId(),
                "ORDER_PLACED",
                List.of(buyerId, restaurant.getOwnerUserId()),
                List.of("ADMIN"),
                "New Order Placed",
                "Order " + savedOrder.getOrderNumber() + " placed at " + restaurant.getName(),
                Map.of(
                        "orderId", savedOrder.getId(),
                        "orderNumber", savedOrder.getOrderNumber(),
                        "restaurantId", restaurant.getId(),
                        "status", savedOrder.getStatus()
                )
        );

        return orderDtoMapper.toDtoWithOtp(savedOrder, rawDeliveryOtp);
    }

    public static final int REGENERATION_COOLDOWN_SECONDS = 60;
    public static final int MAX_REGENERATIONS_PER_ORDER = 5;

    @Transactional
    public DeliveryOtpDto issueBuyerDeliveryOtp(String buyerId, String orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseGet(() -> orderRepository.findById(orderId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found")));
        if (!buyerId.equals(order.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this order");
        }
        String status = order.getStatus() != null ? order.getStatus().toUpperCase(Locale.ROOT) : "";
        if (OrderStatus.DELIVERED.name().equals(status)
                || OrderStatus.CANCELLED.name().equals(status)
                || OrderStatus.REJECTED.name().equals(status)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ORDER_ALREADY_TERMINAL",
                    "Delivery OTP is not available for orders in status " + order.getStatus()
            );
        }

        Instant now = Instant.now();

        Instant lastGen = order.getDeliveryOtpLastGeneratedAt() != null
                ? order.getDeliveryOtpLastGeneratedAt()
                : order.getDeliveryOtpCreatedAt();
        if (lastGen != null) {
            long secondsElapsed = java.time.Duration.between(lastGen, now).getSeconds();
            if (secondsElapsed < REGENERATION_COOLDOWN_SECONDS) {
                long waitSeconds = REGENERATION_COOLDOWN_SECONDS - secondsElapsed;
                throw new ApiException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "OTP_REGENERATION_COOLDOWN",
                        "Please wait " + waitSeconds + " seconds before requesting a new OTP."
                );
            }
        }

        int currentRegenCount = order.getDeliveryOtpRegenerationCount() != null
                ? order.getDeliveryOtpRegenerationCount()
                : 0;
        if (currentRegenCount >= MAX_REGENERATIONS_PER_ORDER) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "OTP_MAX_REGENERATIONS_EXCEEDED",
                    "Maximum OTP regenerations reached for this order (" + MAX_REGENERATIONS_PER_ORDER + "). Please contact support."
            );
        }

        String rawOtp = deliveryOtpService.generateOtp();
        order.setDeliveryOtpHash(deliveryOtpService.hashOtp(rawOtp));
        order.setDeliveryOtpCreatedAt(now);
        order.setDeliveryOtpLastGeneratedAt(now);
        order.setDeliveryOtpFailedAttempts(0);
        order.setDeliveryOtpRegenerationCount(currentRegenCount + 1);

        Order saved = orderRepository.save(order);
        return new DeliveryOtpDto(saved.getId(), saved.getOrderNumber(), rawOtp);
    }

    @Transactional(readOnly = true)
    public List<OrderDto> listBuyerOrders(String buyerId) {
        return orderRepository.findByUserIdOrderByPlacedAtDescTimestampDesc(buyerId).stream()
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderDto getOrderDetails(String requesterId, boolean isAdmin, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));

        boolean isBuyer = requesterId.equals(order.getUserId());
        boolean isDriver = requesterId.equals(order.getDeliveryPersonId());
        boolean isSellerOwner = order.getRestaurantId() != null && restaurantRepository.findById(order.getRestaurantId())
                .map(r -> requesterId.equals(r.getOwnerUserId()))
                .orElse(false);

        if (!isAdmin && !isBuyer && !isDriver && !isSellerOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have access to this order");
        }
        return orderDtoMapper.toDto(order);
    }

    @Transactional
    public OrderDto cancelBuyerOrder(String buyerId, String orderId, String reason) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (!buyerId.equals(order.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this order");
        }
        if (!OrderStatus.PLACED.name().equalsIgnoreCase(order.getStatus())
                && !OrderStatus.AWAITING_SELLER.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CANCEL_ORDER",
                    "Order can only be cancelled before restaurant acceptance");
        }
        String prev = order.getStatus();
        order.setStatus(OrderStatus.CANCELLED.name());
        order.setRejectionReason(reason != null && !reason.isBlank() ? reason.trim() : "Cancelled by buyer");
        Order saved = orderRepository.save(order);

        recordHistory(orderId, prev, OrderStatus.CANCELLED.name(), buyerId, "BUYER", order.getRejectionReason());
        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_CANCELLED",
                targetsForOrder(saved),
                List.of("ADMIN"),
                "Order Cancelled",
                "Order " + saved.getOrderNumber() + " was cancelled by buyer",
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );
        return orderDtoMapper.toDto(saved);
    }

    @Transactional(readOnly = true)
    public List<OrderDto> listSellerOrders(String sellerUserId, String restaurantIdFilter, String statusFilter) {
        List<Restaurant> owned = restaurantRepository.findByOwnerUserIdOrderByCreatedAtDesc(sellerUserId);
        if (owned.isEmpty()) {
            return List.of();
        }
        List<String> targetIds;
        if (restaurantIdFilter != null && !restaurantIdFilter.isBlank()) {
            boolean ownsTarget = owned.stream().anyMatch(r -> r.getId().equals(restaurantIdFilter.trim()));
            if (!ownsTarget) {
                throw new ApiException(HttpStatus.FORBIDDEN, "NOT_RESTAURANT_OWNER", "You do not own this restaurant");
            }
            targetIds = List.of(restaurantIdFilter.trim());
        } else {
            targetIds = owned.stream().map(Restaurant::getId).toList();
        }

        return orderRepository.findByRestaurantIdInOrderByPlacedAtDescTimestampDesc(targetIds).stream()
                .filter(o -> statusFilter == null || statusFilter.isBlank() || statusFilter.equalsIgnoreCase(o.getStatus()))
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @Transactional
    public OrderDto sellerAcceptOrder(String sellerUserId, String orderId, OrderTransitionRequest request) {
        Order order = requireSellerOwnedOrder(sellerUserId, orderId);
        if (!OrderStatus.AWAITING_SELLER.name().equalsIgnoreCase(order.getStatus())
                && !OrderStatus.PLACED.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Order cannot be accepted from status " + order.getStatus());
        }
        String prev = order.getStatus();
        order.setStatus(OrderStatus.ACCEPTED.name());
        order.setEstimatedPrepMinutes(request != null && request.estimatedPrepMinutes() != null && request.estimatedPrepMinutes() > 0
                ? request.estimatedPrepMinutes()
                : 20);
        Order saved = orderRepository.save(order);
        recordHistory(orderId, prev, OrderStatus.ACCEPTED.name(), sellerUserId, "SELLER",
                "Accepted by restaurant (est. " + order.getEstimatedPrepMinutes() + " min)");
        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_ACCEPTED",
                List.of(saved.getUserId(), sellerUserId),
                List.of(),
                "Order Accepted",
                "Restaurant accepted order " + saved.getOrderNumber() + " (est. " + saved.getEstimatedPrepMinutes() + " min)",
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );
        return orderDtoMapper.toDto(saved);
    }

    @Transactional
    public OrderDto sellerRejectOrder(String sellerUserId, String orderId, OrderTransitionRequest request) {
        Order order = requireSellerOwnedOrder(sellerUserId, orderId);
        if (!OrderStatus.AWAITING_SELLER.name().equalsIgnoreCase(order.getStatus())
                && !OrderStatus.PLACED.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Order cannot be rejected from status " + order.getStatus());
        }
        String prev = order.getStatus();
        String reason = request != null && request.reason() != null && !request.reason().isBlank()
                ? request.reason().trim()
                : "Rejected by restaurant";
        order.setStatus(OrderStatus.REJECTED.name());
        order.setRejectionReason(reason);
        Order saved = orderRepository.save(order);
        recordHistory(orderId, prev, OrderStatus.REJECTED.name(), sellerUserId, "SELLER", reason);
        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_REJECTED",
                List.of(saved.getUserId(), sellerUserId),
                List.of("ADMIN"),
                "Order Rejected",
                "Order " + saved.getOrderNumber() + " rejected: " + reason,
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );
        return orderDtoMapper.toDto(saved);
    }

    @Transactional
    public OrderDto sellerMarkPreparing(String sellerUserId, String orderId) {
        Order order = requireSellerOwnedOrder(sellerUserId, orderId);
        if (!OrderStatus.ACCEPTED.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Order must be ACCEPTED before moving to PREPARING");
        }
        order.setStatus(OrderStatus.PREPARING.name());
        Order saved = orderRepository.save(order);
        recordHistory(orderId, OrderStatus.ACCEPTED.name(), OrderStatus.PREPARING.name(),
                sellerUserId, "SELLER", "Kitchen started preparing order");
        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_PREPARING",
                List.of(saved.getUserId(), sellerUserId),
                List.of(),
                "Order Preparing",
                "Kitchen started preparing order " + saved.getOrderNumber(),
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );
        return orderDtoMapper.toDto(saved);
    }

    @Transactional
    public OrderDto sellerMarkReady(String sellerUserId, String orderId) {
        Order order = requireSellerOwnedOrder(sellerUserId, orderId);
        if (!OrderStatus.ACCEPTED.name().equalsIgnoreCase(order.getStatus())
                && !OrderStatus.PREPARING.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_ORDER_TRANSITION",
                    "Order must be ACCEPTED or PREPARING before marking READY_FOR_PICKUP");
        }
        String prev = order.getStatus();
        order.setStatus(OrderStatus.READY_FOR_PICKUP.name());
        Order saved = orderRepository.save(order);
        recordHistory(orderId, prev, OrderStatus.READY_FOR_PICKUP.name(),
                sellerUserId, "SELLER", "Order ready for pickup; initiating delivery dispatch");

        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_READY_FOR_PICKUP",
                List.of(saved.getUserId(), sellerUserId),
                List.of("ADMIN"),
                "Order Ready for Pickup",
                "Order " + saved.getOrderNumber() + " is ready for pickup",
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );

        dispatchService.dispatchOrder(orderId);
        return orderDtoMapper.toDto(orderRepository.findById(orderId).orElse(saved));
    }

    @Transactional(readOnly = true)
    public List<OrderDto> adminListOrders(String status, String cityId) {
        return orderRepository.findAllByOrderByPlacedAtDescTimestampDesc().stream()
                .filter(o -> status == null || status.isBlank() || status.equalsIgnoreCase(o.getStatus()))
                .filter(o -> cityId == null || cityId.isBlank() || cityId.equals(o.getCityId()))
                .map(orderDtoMapper::toDto)
                .toList();
    }

    @Transactional
    public OrderDto adminCancelOrder(String adminId, String orderId, String reason, String ipAddress) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (OrderStatus.DELIVERED.name().equalsIgnoreCase(order.getStatus())
                || OrderStatus.CANCELLED.name().equalsIgnoreCase(order.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CANCEL_ORDER",
                    "Order is already " + order.getStatus());
        }
        String prev = order.getStatus();
        String note = reason != null && !reason.isBlank() ? reason.trim() : "Cancelled by admin";
        order.setStatus(OrderStatus.CANCELLED.name());
        order.setRejectionReason(note);
        Order saved = orderRepository.save(order);

        recordHistory(orderId, prev, OrderStatus.CANCELLED.name(), adminId, "ADMIN", note);
        auditService.record(adminId, "ADMIN", "CANCEL_ORDER", "ORDER", orderId,
                "{\"reason\":\"" + note.replace("\"", "'") + "\"}", ipAddress);
        outboxService.publish(
                "ORDER",
                saved.getId(),
                "ORDER_CANCELLED",
                targetsForOrder(saved),
                List.of("ADMIN"),
                "Order Cancelled by Admin",
                "Order " + saved.getOrderNumber() + " cancelled: " + note,
                Map.of("orderId", saved.getId(), "status", saved.getStatus())
        );
        return orderDtoMapper.toDto(saved);
    }

    private List<String> targetsForOrder(Order order) {
        List<String> targets = new ArrayList<>();
        if (order.getUserId() != null) targets.add(order.getUserId());
        if (order.getDeliveryPersonId() != null) targets.add(order.getDeliveryPersonId());
        if (order.getRestaurantId() != null) {
            restaurantRepository.findById(order.getRestaurantId())
                    .map(Restaurant::getOwnerUserId)
                    .ifPresent(targets::add);
        }
        return targets;
    }

    private Order requireSellerOwnedOrder(String sellerUserId, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (order.getRestaurantId() != null) {
            restaurantService.requireOwnedRestaurant(sellerUserId, order.getRestaurantId());
        } else {
            boolean ownsAnyItem = order.getItems() != null && order.getItems().stream()
                    .anyMatch(i -> sellerUserId.equals(i.getSellerId()));
            if (!ownsAnyItem) {
                throw new ApiException(HttpStatus.FORBIDDEN, "NOT_RESTAURANT_OWNER", "You do not own this order's restaurant");
            }
        }
        return order;
    }

    private record CartLine(FoodItem food, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {}
    private record CartComputation(
            Restaurant restaurant,
            List<CartLine> lines,
            int totalQuantity,
            BigDecimal itemSubtotal,
            BigDecimal taxAmount,
            BigDecimal discountAmount,
            BigDecimal deliveryFee,
            BigDecimal totalAmount,
            Double distanceKm,
            Double deliveryLat,
            Double deliveryLng,
            String resolvedAddressText
    ) {}

    private CartComputation computeFromCart(String buyerId, String addressId, Double reqLat, Double reqLng) {
        List<CartItem> cartItems = cartItemRepository.findByUserId(buyerId);
        if (cartItems.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_CART", "Your cart is empty");
        }

        Cart cart = cartRepository.findByUserId(buyerId).orElse(null);
        String restaurantId = cart != null ? cart.getRestaurantId() : cartItems.get(0).getRestaurantId();

        List<CartLine> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int totalQty = 0;

        for (CartItem ci : cartItems) {
            FoodItem food = foodItemRepository.findById(ci.getFoodItemId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND",
                            "Food item no longer exists: " + ci.getName()));
            if (!Boolean.TRUE.equals(food.getIsAvailable())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ITEM_UNAVAILABLE",
                        food.getName() + " is currently unavailable");
            }
            if (restaurantId == null) {
                restaurantId = food.getRestaurantId();
            } else if (!restaurantId.equals(food.getRestaurantId())) {
                throw new ApiException(HttpStatus.CONFLICT, "CART_RESTAURANT_CONFLICT",
                        "Cart contains items from multiple restaurants. Please clear your cart first.");
            }
            int qty = ci.getQuantity() != null && ci.getQuantity() > 0 ? ci.getQuantity() : 1;
            BigDecimal unit = BigDecimal.valueOf(food.getPrice() != null ? food.getPrice() : 0.0)
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unit.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(lineTotal);
            totalQty += qty;
            lines.add(new CartLine(food, qty, unit, lineTotal));
        }

        if (restaurantId == null || restaurantId.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESTAURANT_NOT_FOUND", "Could not resolve restaurant for cart");
        }
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Restaurant not found"));
        if (!"APPROVED".equalsIgnoreCase(restaurant.getApprovalStatus()) || !Boolean.TRUE.equals(restaurant.getIsOnline())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESTAURANT_OFFLINE",
                    restaurant.getName() + " is currently offline");
        }

        Double dLat = reqLat;
        Double dLng = reqLng;
        String addressText = null;
        if (addressId != null && !addressId.isBlank()) {
            BuyerAddress addr = addressService.requireOwnedAddress(buyerId, addressId.trim());
            if (addr.getCityId() != null && !addr.getCityId().equals(restaurant.getCityId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "CROSS_CITY_ORDER_NOT_ALLOWED",
                        "Selected delivery address is in a different city than the restaurant");
            }
            if (dLat == null) dLat = addr.getLat();
            if (dLng == null) dLng = addr.getLng();
            addressText = addr.getAddressLine()
                    + (addr.getLandmark() != null && !addr.getLandmark().isBlank() ? ", " + addr.getLandmark() : "");
        }

        double distanceKm = 1.5;
        if (dLat != null && dLng != null) {
            distanceKm = GeoUtils.haversineKm(restaurant.getLat(), restaurant.getLng(), dLat, dLng);
        } else {
            dLat = restaurant.getLat();
            dLng = restaurant.getLng();
        }

        BigDecimal tax = subtotal.multiply(TAX_RATE).setScale(2, RoundingMode.HALF_UP);
        BigDecimal deliveryFee = BASE_DELIVERY_FEE;
        if (distanceKm > 3.0) {
            double extraKm = Math.ceil(distanceKm - 3.0);
            deliveryFee = deliveryFee.add(EXTRA_PER_KM_FEE.multiply(BigDecimal.valueOf(extraKm)));
        }
        deliveryFee = deliveryFee.setScale(2, RoundingMode.HALF_UP);
        BigDecimal discount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(tax).add(deliveryFee).subtract(discount).setScale(2, RoundingMode.HALF_UP);

        return new CartComputation(
                restaurant,
                lines,
                totalQty,
                subtotal.setScale(2, RoundingMode.HALF_UP),
                tax,
                discount,
                deliveryFee,
                total,
                Math.round(distanceKm * 100.0) / 100.0,
                dLat,
                dLng,
                addressText
        );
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

    private String generateOrderNumber() {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        return "OP-" + (System.currentTimeMillis() % 1_000_000) + "-" + suffix;
    }
}
