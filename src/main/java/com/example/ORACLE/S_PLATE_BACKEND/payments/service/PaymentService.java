package com.example.ORACLE.S_PLATE_BACKEND.payments.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.finance.service.FinanceService;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.OutboxService;
import com.example.ORACLE.S_PLATE_BACKEND.payments.*;
import com.example.ORACLE.S_PLATE_BACKEND.payments.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.repository.OrderRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final RefundRepository refundRepository;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final RazorpayGatewayClient gatewayClient;
    private final RazorpaySignatureVerifier signatureVerifier;
    private final FinanceService financeService;
    private final OutboxService outboxService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    @Value("${razorpay.key-id:}")
    private String keyId;

    @Value("${razorpay.key-secret:}")
    private String keySecret;

    @Value("${razorpay.webhook-secret:}")
    private String webhookSecret;

    public PaymentService(PaymentRepository paymentRepository,
                          PaymentTransactionRepository transactionRepository,
                          RefundRepository refundRepository,
                          OrderRepository orderRepository,
                          RestaurantRepository restaurantRepository,
                          RazorpayGatewayClient gatewayClient,
                          RazorpaySignatureVerifier signatureVerifier,
                          FinanceService financeService,
                          OutboxService outboxService,
                          AuditService auditService,
                          ObjectMapper objectMapper) {
        this.paymentRepository = paymentRepository;
        this.transactionRepository = transactionRepository;
        this.refundRepository = refundRepository;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.gatewayClient = gatewayClient;
        this.signatureVerifier = signatureVerifier;
        this.financeService = financeService;
        this.outboxService = outboxService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public PaymentConfigDto getConfig() {
        boolean configured = gatewayClient.isConfigured();
        String mode = !configured ? "UNCONFIGURED"
                : (keyId.startsWith("rzp_live_") ? "LIVE" : "TEST");
        return new PaymentConfigDto(
                configured,
                configured ? keyId : "",
                "INR",
                financeService.isRouteLive(),
                financeService.isRazorpayXLive(),
                mode
        );
    }

    @Transactional
    public RazorpayOrderResponse createRazorpayOrder(String buyerId, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (!buyerId.equals(order.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this order");
        }
        if (!"RAZORPAY".equalsIgnoreCase(order.getPaymentMethod())) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_ONLINE_PAYMENT",
                    "Order payment method is " + order.getPaymentMethod());
        }
        if ("PAID".equalsIgnoreCase(order.getPaymentStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_PAID", "Order is already paid");
        }

        Payment payment = paymentRepository.findByOrderId(orderId).orElseGet(() -> {
            Payment p = new Payment();
            p.setOrderId(orderId);
            p.setProvider("RAZORPAY");
            p.setAmount(BigDecimal.valueOf(order.getTotalAmount() != null ? order.getTotalAmount() : 0.0)
                    .setScale(2, RoundingMode.HALF_UP));
            p.setCurrency("INR");
            p.setStatus("PENDING");
            return paymentRepository.save(p);
        });

        long amountPaise = payment.getAmount().multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();

        if (payment.getGatewayOrderId() == null || payment.getGatewayOrderId().isBlank()) {
            RazorpayGatewayClient.GatewayOrderResult res = gatewayClient.createOrder(
                    amountPaise,
                    payment.getCurrency(),
                    order.getOrderNumber() != null ? order.getOrderNumber() : order.getId()
            );
            payment.setGatewayOrderId(res.gatewayOrderId());
            payment.setStatus("CREATED");
            payment.setUpdatedAt(Instant.now());
            paymentRepository.save(payment);

            recordTx(payment.getId(), "GATEWAY_ORDER_CREATED", null, false,
                    "{\"gatewayOrderId\":\"" + res.gatewayOrderId() + "\"}");
        }

        return new RazorpayOrderResponse(
                payment.getId(),
                order.getId(),
                payment.getGatewayOrderId(),
                payment.getAmount(),
                amountPaise,
                payment.getCurrency(),
                keyId,
                payment.getStatus()
        );
    }

    @Transactional
    public PaymentStatusDto verifyRazorpayPayment(String buyerId, VerifyRazorpayPaymentRequest request) {
        Order order = orderRepository.findById(request.orderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (!buyerId.equals(order.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this order");
        }

        Payment payment = paymentRepository.findByOrderId(order.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment record not found"));

        if (payment.getGatewayOrderId() == null || !payment.getGatewayOrderId().equals(request.razorpayOrderId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ORDER_ID_MISMATCH",
                    "Razorpay order ID does not match stored payment");
        }

        boolean valid = signatureVerifier.verifyPaymentSignature(
                request.razorpayOrderId(),
                request.razorpayPaymentId(),
                request.razorpaySignature(),
                keySecret
        );
        if (!valid) {
            recordTx(payment.getId(), "SIGNATURE_VERIFICATION_FAILED", null, false,
                    "{\"razorpayPaymentId\":\"" + request.razorpayPaymentId() + "\"}");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_PAYMENT_SIGNATURE",
                    "Razorpay payment signature verification failed");
        }

        if (!"CAPTURED".equalsIgnoreCase(payment.getStatus())) {
            payment.setGatewayPaymentId(request.razorpayPaymentId());
            payment.setStatus("CAPTURED");
            payment.setUpdatedAt(Instant.now());
            paymentRepository.save(payment);

            order.setPaymentStatus("PAID");
            orderRepository.save(order);

            recordTx(payment.getId(), "PAYMENT_VERIFIED",
                    "verify:" + request.razorpayPaymentId(), true,
                    "{\"razorpayPaymentId\":\"" + request.razorpayPaymentId() + "\"}");

            financeService.recordOnlineCollection(order, payment);

            outboxService.publish(
                    "PAYMENT",
                    payment.getId(),
                    "PAYMENT_CAPTURED",
                    List.of(order.getUserId()),
                    List.of("ADMIN"),
                    "Payment Confirmed",
                    "Payment received for order " + order.getOrderNumber(),
                    Map.of("orderId", order.getId(), "paymentId", payment.getId(), "status", "PAID")
            );
        }

        return toStatusDto(payment);
    }

    @Transactional
    public void handleWebhook(String rawBody, String signatureHeader, String eventIdHeader) {
        if (!signatureVerifier.verifyWebhookSignature(rawBody, signatureHeader, webhookSecret)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE",
                    "Invalid Razorpay webhook signature");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_PAYLOAD", "Malformed JSON webhook body");
        }

        String eventName = root.path("event").asText("");
        JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
        JsonNode refundEntity = root.path("payload").path("refund").path("entity");

        String gatewayOrderId = paymentEntity.path("order_id").asText("");
        String gatewayPaymentId = paymentEntity.path("id").asText("");
        if (gatewayPaymentId.isBlank()) {
            gatewayPaymentId = refundEntity.path("payment_id").asText("");
        }

        String eventId = (eventIdHeader != null && !eventIdHeader.isBlank())
                ? eventIdHeader.trim()
                : eventName + ":" + gatewayOrderId + ":" + gatewayPaymentId + ":" + refundEntity.path("id").asText("");

        if (transactionRepository.existsByGatewayEventId(eventId)) {
            return;
        }

        Payment payment = null;
        if (!gatewayOrderId.isBlank()) {
            payment = paymentRepository.findByGatewayOrderId(gatewayOrderId).orElse(null);
        }
        if (payment == null && !gatewayPaymentId.isBlank()) {
            payment = paymentRepository.findByGatewayPaymentId(gatewayPaymentId).orElse(null);
        }
        if (payment == null) {
            return;
        }

        Order order = orderRepository.findById(payment.getOrderId()).orElse(null);
        if ("payment.captured".equalsIgnoreCase(eventName)) {
            if (!"CAPTURED".equalsIgnoreCase(payment.getStatus())
                    && !"REFUNDED".equalsIgnoreCase(payment.getStatus())
                    && !"PARTIALLY_REFUNDED".equalsIgnoreCase(payment.getStatus())) {
                payment.setGatewayPaymentId(gatewayPaymentId);
                payment.setStatus("CAPTURED");
                payment.setUpdatedAt(Instant.now());
                paymentRepository.save(payment);
                if (order != null) {
                    order.setPaymentStatus("PAID");
                    orderRepository.save(order);
                    financeService.recordOnlineCollection(order, payment);
                }
            }
        } else if ("payment.failed".equalsIgnoreCase(eventName)) {
            if (!"CAPTURED".equalsIgnoreCase(payment.getStatus())
                    && !"REFUNDED".equalsIgnoreCase(payment.getStatus())) {
                payment.setStatus("FAILED");
                payment.setUpdatedAt(Instant.now());
                paymentRepository.save(payment);
                if (order != null) {
                    order.setPaymentStatus("FAILED");
                    orderRepository.save(order);
                }
            }
        } else if ("refund.processed".equalsIgnoreCase(eventName) || "refund.failed".equalsIgnoreCase(eventName)) {
            String gwRefundId = refundEntity.path("id").asText("");
            if (!gwRefundId.isBlank()) {
                refundRepository.findByPaymentIdOrderByCreatedAtDesc(payment.getId()).stream()
                        .filter(r -> gwRefundId.equals(r.getGatewayRefundId()))
                        .findFirst()
                        .ifPresent(r -> {
                            boolean processed = "refund.processed".equalsIgnoreCase(eventName);
                            r.setStatus(processed ? "PROCESSED" : "FAILED");
                            refundRepository.save(r);
                        });
            }
        }

        recordTx(payment.getId(), "WEBHOOK_" + eventName.toUpperCase().replace(".", "_"),
                eventId, true, rawBody);
    }

    @Transactional(readOnly = true)
    public PaymentStatusDto getOrderPaymentStatus(String requesterId, boolean isAdmin, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        boolean isBuyer = requesterId.equals(order.getUserId());
        boolean isSellerOwner = order.getRestaurantId() != null && restaurantRepository.findById(order.getRestaurantId())
                .map(r -> requesterId.equals(r.getOwnerUserId()))
                .orElse(false);
        if (!isAdmin && !isBuyer && !isSellerOwner) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied to payment status");
        }
        Payment payment = paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment record not found"));
        return toStatusDto(payment);
    }

    @Transactional
    public RefundDto initiateRefund(String adminId, RefundRequest request) {
        Order order = orderRepository.findById(request.orderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        Payment payment = paymentRepository.findByOrderId(order.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment record not found"));

        if (!"RAZORPAY".equalsIgnoreCase(payment.getProvider()) || payment.getGatewayPaymentId() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "REFUND_NOT_APPLICABLE",
                    "Gateway refund requires a captured Razorpay payment");
        }

        BigDecimal alreadyRefunded = refundRepository.findByPaymentIdOrderByCreatedAtDesc(payment.getId()).stream()
                .filter(r -> !"FAILED".equalsIgnoreCase(r.getStatus()))
                .map(Refund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal refundAmount = request.amount() != null
                ? request.amount().setScale(2, RoundingMode.HALF_UP)
                : payment.getAmount().subtract(alreadyRefunded);

        if (refundAmount.compareTo(BigDecimal.ZERO) <= 0
                || alreadyRefunded.add(refundAmount).compareTo(payment.getAmount()) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REFUND_AMOUNT",
                    "Refund amount exceeds remaining refundable balance");
        }

        long paise = refundAmount.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValue();
        RazorpayGatewayClient.GatewayRefundResult gwRes = gatewayClient.createRefund(
                payment.getGatewayPaymentId(), paise, request.reason()
        );

        String gatewayStatus = gwRes.status() != null ? gwRes.status().trim().toUpperCase() : "PENDING";
        if ("FAILED".equals(gatewayStatus)) {
            Refund failedRefund = new Refund();
            failedRefund.setPaymentId(payment.getId());
            failedRefund.setOrderId(order.getId());
            failedRefund.setGatewayRefundId(gwRes.gatewayRefundId());
            failedRefund.setAmount(refundAmount);
            failedRefund.setReason(request.reason());
            failedRefund.setStatus("FAILED");
            failedRefund.setInitiatedByUserId(adminId);
            refundRepository.save(failedRefund);
            recordTx(payment.getId(), "REFUND_FAILED", "refund:" + gwRes.gatewayRefundId(), true,
                    "{\"refundId\":\"" + gwRes.gatewayRefundId() + "\",\"status\":\"failed\"}");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_REFUND_FAILED",
                    "Razorpay rejected the refund request");
        }

        Refund refund = new Refund();
        refund.setPaymentId(payment.getId());
        refund.setOrderId(order.getId());
        refund.setGatewayRefundId(gwRes.gatewayRefundId());
        refund.setAmount(refundAmount);
        refund.setReason(request.reason());
        refund.setStatus("PROCESSED".equals(gatewayStatus) ? "PROCESSED" : "PENDING");
        refund.setInitiatedByUserId(adminId);
        Refund savedRefund = refundRepository.save(refund);

        if ("PROCESSED".equals(savedRefund.getStatus())) {
            BigDecimal totalRefunded = alreadyRefunded.add(refundAmount);
            boolean fullRefund = totalRefunded.compareTo(payment.getAmount()) >= 0;
            payment.setStatus(fullRefund ? "REFUNDED" : "PARTIALLY_REFUNDED");
            payment.setUpdatedAt(Instant.now());
            paymentRepository.save(payment);

            order.setPaymentStatus(fullRefund ? "REFUNDED" : "PARTIALLY_REFUNDED");
            orderRepository.save(order);

            financeService.recordRefundLedger(order, savedRefund);
        }

        recordTx(payment.getId(), "REFUND_" + savedRefund.getStatus(), "refund:" + gwRes.gatewayRefundId(), true,
                "{\"refundId\":\"" + gwRes.gatewayRefundId() + "\",\"amount\":" + refundAmount + "}");
        auditService.record(adminId, "ADMIN", "INITIATE_REFUND", "REFUND", savedRefund.getId(),
                "{\"orderId\":\"" + order.getId() + "\",\"amount\":" + refundAmount + ",\"status\":\"" + savedRefund.getStatus() + "\"}", null);

        outboxService.publish(
                "PAYMENT",
                payment.getId(),
                "PAYMENT_REFUNDED",
                List.of(order.getUserId()),
                List.of("ADMIN"),
                "Refund " + ("PROCESSED".equals(savedRefund.getStatus()) ? "Processed" : "Initiated"),
                "Refund of ₹" + refundAmount + " for order " + order.getOrderNumber() + " (" + savedRefund.getStatus() + ")",
                Map.of("orderId", order.getId(), "refundId", savedRefund.getId(), "amount", refundAmount)
        );

        return toRefundDto(savedRefund);
    }

    private void recordTx(String paymentId, String eventType, String gatewayEventId,
                          boolean verified, String payloadJson) {
        PaymentTransaction tx = new PaymentTransaction();
        tx.setPaymentId(paymentId);
        tx.setEventType(eventType);
        tx.setGatewayEventId(gatewayEventId);
        tx.setSignatureVerified(verified);
        tx.setPayloadJson(payloadJson);
        transactionRepository.save(tx);
    }

    private PaymentStatusDto toStatusDto(Payment payment) {
        List<RefundDto> refunds = refundRepository.findByPaymentIdOrderByCreatedAtDesc(payment.getId()).stream()
                .map(this::toRefundDto)
                .toList();
        return new PaymentStatusDto(
                payment.getId(),
                payment.getOrderId(),
                payment.getProvider(),
                payment.getGatewayOrderId(),
                payment.getGatewayPaymentId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getCodCollectedAt(),
                payment.getCreatedAt(),
                refunds
        );
    }

    private RefundDto toRefundDto(Refund r) {
        return new RefundDto(
                r.getId(),
                r.getPaymentId(),
                r.getOrderId(),
                r.getGatewayRefundId(),
                r.getAmount(),
                r.getReason(),
                r.getStatus(),
                r.getCreatedAt()
        );
    }
}
