package com.example.ORACLE.S_PLATE_BACKEND.finance.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.Order;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.finance.*;
import com.example.ORACLE.S_PLATE_BACKEND.finance.dto.*;
import com.example.ORACLE.S_PLATE_BACKEND.payments.Payment;
import com.example.ORACLE.S_PLATE_BACKEND.payments.PaymentRepository;
import com.example.ORACLE.S_PLATE_BACKEND.payments.Refund;
import com.example.ORACLE.S_PLATE_BACKEND.payments.RefundRepository;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class FinanceService {

    private static final BigDecimal DEFAULT_COMMISSION_RATE = BigDecimal.valueOf(15.00);
    private static final BigDecimal DEFAULT_DELIVERY_FEE = BigDecimal.valueOf(35.00);

    private final FinancialLedgerRepository ledgerRepository;
    private final SellerSettlementRepository settlementRepository;
    private final DeliveryPayoutRepository payoutRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final RestaurantRepository restaurantRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    @Value("${razorpay.key-id:}")
    private String razorpayKeyId;

    @Value("${razorpay.key-secret:}")
    private String razorpayKeySecret;

    @Value("${razorpay.route-enabled:false}")
    private boolean routeEnabled;

    @Value("${razorpayx.enabled:false}")
    private boolean razorpayXEnabled;

    @Value("${razorpayx.account-number:}")
    private String razorpayXAccountNumber;

    public FinanceService(FinancialLedgerRepository ledgerRepository,
                          SellerSettlementRepository settlementRepository,
                          DeliveryPayoutRepository payoutRepository,
                          PaymentRepository paymentRepository,
                          RefundRepository refundRepository,
                          RestaurantRepository restaurantRepository,
                          UserRepository userRepository,
                          AuditService auditService) {
        this.ledgerRepository = ledgerRepository;
        this.settlementRepository = settlementRepository;
        this.payoutRepository = payoutRepository;
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.restaurantRepository = restaurantRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    public boolean isRazorpayConfigured() {
        return razorpayKeyId != null && !razorpayKeyId.isBlank()
                && razorpayKeySecret != null && !razorpayKeySecret.isBlank();
    }

    public boolean isRouteLive() {
        return isRazorpayConfigured() && routeEnabled;
    }

    public boolean isRazorpayXLive() {
        return isRazorpayConfigured() && razorpayXEnabled
                && razorpayXAccountNumber != null && !razorpayXAccountNumber.isBlank();
    }

    @Transactional
    public void recordOnlineCollection(Order order, Payment payment) {
        if (ledgerRepository.existsByOrderIdAndEntryType(order.getId(), "CUSTOMER_COLLECTION")) {
            return;
        }
        FinancialLedgerEntry entry = new FinancialLedgerEntry();
        entry.setOrderId(order.getId());
        entry.setPaymentId(payment.getId());
        entry.setEntryType("CUSTOMER_COLLECTION");
        entry.setBeneficiaryType("PLATFORM");
        entry.setBeneficiaryId("PLATFORM");
        entry.setDirection("CREDIT");
        entry.setAmount(payment.getAmount().setScale(2, RoundingMode.HALF_UP));
        entry.setReferenceId(payment.getGatewayPaymentId());
        ledgerRepository.save(entry);
    }

    @Transactional
    public void recordRefundLedger(Order order, Refund refund) {
        FinancialLedgerEntry entry = new FinancialLedgerEntry();
        entry.setOrderId(order.getId());
        entry.setPaymentId(refund.getPaymentId());
        entry.setEntryType("REFUND_DEBIT");
        entry.setBeneficiaryType("PLATFORM");
        entry.setBeneficiaryId("PLATFORM");
        entry.setDirection("DEBIT");
        entry.setAmount(refund.getAmount().setScale(2, RoundingMode.HALF_UP));
        entry.setReferenceId(refund.getGatewayRefundId() != null ? refund.getGatewayRefundId() : refund.getId());
        ledgerRepository.save(entry);
    }

    @Transactional
    public void recordOrderDeliveryLedger(Order order, String driverUserId) {
        if (ledgerRepository.existsByOrderIdAndEntryType(order.getId(), "SELLER_EARNING")) {
            return;
        }
        Payment payment = paymentRepository.findByOrderId(order.getId()).orElse(null);
        String paymentId = payment != null ? payment.getId() : null;

        Restaurant restaurant = order.getRestaurantId() != null
                ? restaurantRepository.findById(order.getRestaurantId()).orElse(null)
                : null;
        BigDecimal commissionRate = (restaurant != null && restaurant.getCommissionRate() != null)
                ? restaurant.getCommissionRate()
                : DEFAULT_COMMISSION_RATE;

        BigDecimal orderTotal = BigDecimal.valueOf(order.getTotalAmount() != null ? order.getTotalAmount() : 0.0)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal deliveryFee = (order.getDeliveryFee() != null && order.getDeliveryFee().compareTo(BigDecimal.ZERO) > 0)
                ? order.getDeliveryFee().setScale(2, RoundingMode.HALF_UP)
                : DEFAULT_DELIVERY_FEE;
        BigDecimal commissionBase = (order.getItemSubtotal() != null && order.getItemSubtotal().compareTo(BigDecimal.ZERO) > 0)
                ? order.getItemSubtotal()
                : orderTotal;

        BigDecimal maxCommission = orderTotal.subtract(deliveryFee).max(BigDecimal.ZERO);
        BigDecimal commissionAmount = commissionBase
                .multiply(commissionRate)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                .min(maxCommission);
        BigDecimal sellerNet = orderTotal.subtract(deliveryFee).subtract(commissionAmount).max(BigDecimal.ZERO);

        if ("COD".equalsIgnoreCase(order.getPaymentMethod())) {
            if (!ledgerRepository.existsByOrderIdAndEntryType(order.getId(), "CUSTOMER_COLLECTION")) {
                FinancialLedgerEntry customerCod = new FinancialLedgerEntry();
                customerCod.setOrderId(order.getId());
                customerCod.setPaymentId(paymentId);
                customerCod.setEntryType("CUSTOMER_COLLECTION");
                customerCod.setBeneficiaryType("PLATFORM");
                customerCod.setBeneficiaryId("PLATFORM");
                customerCod.setDirection("CREDIT");
                customerCod.setAmount(orderTotal);
                customerCod.setReferenceId(order.getOrderNumber());
                ledgerRepository.save(customerCod);
            }

            if (driverUserId != null && !driverUserId.isBlank()) {
                FinancialLedgerEntry codHolding = new FinancialLedgerEntry();
                codHolding.setOrderId(order.getId());
                codHolding.setPaymentId(paymentId);
                codHolding.setEntryType("COD_COLLECTION");
                codHolding.setBeneficiaryType("DELIVERY_PARTNER");
                codHolding.setBeneficiaryId(driverUserId);
                codHolding.setDirection("DEBIT");
                codHolding.setAmount(orderTotal);
                codHolding.setReferenceId(order.getOrderNumber());
                ledgerRepository.save(codHolding);
            }
        }

        FinancialLedgerEntry commissionEntry = new FinancialLedgerEntry();
        commissionEntry.setOrderId(order.getId());
        commissionEntry.setPaymentId(paymentId);
        commissionEntry.setEntryType("PLATFORM_COMMISSION");
        commissionEntry.setBeneficiaryType("PLATFORM");
        commissionEntry.setBeneficiaryId("PLATFORM");
        commissionEntry.setDirection("CREDIT");
        commissionEntry.setAmount(commissionAmount);
        commissionEntry.setReferenceId(order.getRestaurantId());
        ledgerRepository.save(commissionEntry);

        if (order.getRestaurantId() != null) {
            FinancialLedgerEntry sellerEntry = new FinancialLedgerEntry();
            sellerEntry.setOrderId(order.getId());
            sellerEntry.setPaymentId(paymentId);
            sellerEntry.setEntryType("SELLER_EARNING");
            sellerEntry.setBeneficiaryType("RESTAURANT");
            sellerEntry.setBeneficiaryId(order.getRestaurantId());
            sellerEntry.setDirection("CREDIT");
            sellerEntry.setAmount(sellerNet);
            sellerEntry.setReferenceId(order.getOrderNumber());
            ledgerRepository.save(sellerEntry);
        }

        if (driverUserId != null && !driverUserId.isBlank()) {
            FinancialLedgerEntry deliveryEntry = new FinancialLedgerEntry();
            deliveryEntry.setOrderId(order.getId());
            deliveryEntry.setPaymentId(paymentId);
            deliveryEntry.setEntryType("DELIVERY_EARNING");
            deliveryEntry.setBeneficiaryType("DELIVERY_PARTNER");
            deliveryEntry.setBeneficiaryId(driverUserId);
            deliveryEntry.setDirection("CREDIT");
            deliveryEntry.setAmount(deliveryFee);
            deliveryEntry.setReferenceId(order.getOrderNumber());
            ledgerRepository.save(deliveryEntry);
        }
    }

    @Transactional(readOnly = true)
    public FinanceSummaryDto getAdminSummary() {
        List<FinancialLedgerEntry> all = ledgerRepository.findAll();
        BigDecimal grossRevenue = sumByType(all, "CUSTOMER_COLLECTION");
        BigDecimal platformCommission = sumByType(all, "PLATFORM_COMMISSION");
        BigDecimal sellerNetEarned = sumByType(all, "SELLER_EARNING");
        BigDecimal deliveryGrossEarned = sumByType(all, "DELIVERY_EARNING");
        BigDecimal codCollected = sumByType(all, "COD_COLLECTION");
        BigDecimal totalRefunds = sumByType(all, "REFUND_DEBIT");

        List<SellerSettlement> settlements = settlementRepository.findAll();
        BigDecimal sellerSettled = settlements.stream()
                .filter(s -> "SETTLED".equalsIgnoreCase(s.getStatus()))
                .map(SellerSettlement::getNetAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sellerPending = sellerNetEarned.subtract(sellerSettled).max(BigDecimal.ZERO);

        List<DeliveryPayout> payouts = payoutRepository.findAll();
        BigDecimal deliveryPaidOut = payouts.stream()
                .filter(p -> "PAID".equalsIgnoreCase(p.getStatus()))
                .map(DeliveryPayout::getGrossEarnings)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal deliveryPending = deliveryGrossEarned.subtract(deliveryPaidOut).max(BigDecimal.ZERO);

        long deliveredCount = all.stream()
                .filter(e -> "SELLER_EARNING".equals(e.getEntryType()))
                .map(FinancialLedgerEntry::getOrderId)
                .distinct()
                .count();

        return new FinanceSummaryDto(
                grossRevenue,
                platformCommission,
                sellerNetEarned,
                sellerSettled,
                sellerPending,
                deliveryGrossEarned,
                codCollected,
                deliveryPaidOut,
                deliveryPending,
                totalRefunds,
                deliveredCount,
                isRazorpayConfigured(),
                isRouteLive(),
                isRazorpayXLive()
        );
    }

    @Transactional(readOnly = true)
    public FinanceSummaryDto getSellerSummary(String sellerUserId, String restaurantId) {
        List<Restaurant> owned = restaurantRepository.findByOwnerUserIdOrderByCreatedAtDesc(sellerUserId);
        Set<String> targetIds = new HashSet<>();
        if (restaurantId != null && !restaurantId.isBlank()) {
            boolean owns = owned.stream().anyMatch(r -> r.getId().equals(restaurantId.trim()));
            if (!owns) {
                throw new ApiException(HttpStatus.FORBIDDEN, "NOT_RESTAURANT_OWNER", "You do not own this restaurant");
            }
            targetIds.add(restaurantId.trim());
        } else {
            owned.forEach(r -> targetIds.add(r.getId()));
        }

        if (targetIds.isEmpty()) {
            return new FinanceSummaryDto(
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    0, isRazorpayConfigured(), isRouteLive(), isRazorpayXLive()
            );
        }

        List<FinancialLedgerEntry> entries = ledgerRepository.findAll().stream()
                .filter(e -> ("RESTAURANT".equals(e.getBeneficiaryType()) && targetIds.contains(e.getBeneficiaryId()))
                        || ("PLATFORM_COMMISSION".equals(e.getEntryType()) && targetIds.contains(e.getReferenceId())))
                .toList();

        BigDecimal sellerEarned = sumByType(entries, "SELLER_EARNING");
        BigDecimal commission = sumByType(entries, "PLATFORM_COMMISSION");
        BigDecimal grossSales = sellerEarned.add(commission);

        List<SellerSettlement> settlements = settlementRepository.findBySellerUserIdOrderByCreatedAtDesc(sellerUserId)
                .stream()
                .filter(s -> targetIds.contains(s.getRestaurantId()))
                .toList();
        BigDecimal settled = settlements.stream()
                .filter(s -> "SETTLED".equalsIgnoreCase(s.getStatus()))
                .map(SellerSettlement::getNetAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long deliveredCount = entries.stream()
                .filter(e -> "SELLER_EARNING".equals(e.getEntryType()))
                .map(FinancialLedgerEntry::getOrderId)
                .distinct()
                .count();

        return new FinanceSummaryDto(
                grossSales,
                commission,
                sellerEarned,
                settled,
                sellerEarned.subtract(settled).max(BigDecimal.ZERO),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                deliveredCount,
                isRazorpayConfigured(),
                isRouteLive(),
                isRazorpayXLive()
        );
    }

    @Transactional
    public List<SellerSettlementDto> generateSellerSettlements(String adminId, SettlementRunRequest request) {
        Instant end = request != null && request.periodEnd() != null ? request.periodEnd() : Instant.now();
        Instant start = request != null && request.periodStart() != null
                ? request.periodStart()
                : end.minus(7, ChronoUnit.DAYS);

        List<FinancialLedgerEntry> allEntries = ledgerRepository.findAll();
        Map<String, BigDecimal> totalEarnedByRestaurant = new LinkedHashMap<>();
        Map<String, BigDecimal> totalCommByRestaurant = new LinkedHashMap<>();

        for (FinancialLedgerEntry entry : allEntries) {
            if (entry.getCreatedAt() != null && entry.getCreatedAt().isAfter(end)) {
                continue;
            }
            if ("SELLER_EARNING".equals(entry.getEntryType()) && "RESTAURANT".equals(entry.getBeneficiaryType())) {
                totalEarnedByRestaurant.merge(entry.getBeneficiaryId(), entry.getAmount(), BigDecimal::add);
            } else if ("PLATFORM_COMMISSION".equals(entry.getEntryType()) && entry.getReferenceId() != null) {
                totalCommByRestaurant.merge(entry.getReferenceId(), entry.getAmount(), BigDecimal::add);
            }
        }

        List<SellerSettlement> created = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> entry : totalEarnedByRestaurant.entrySet()) {
            String restId = entry.getKey();
            BigDecimal totalEarned = entry.getValue();
            BigDecimal totalComm = totalCommByRestaurant.getOrDefault(restId, BigDecimal.ZERO);

            List<SellerSettlement> existing = settlementRepository.findByRestaurantIdOrderByCreatedAtDesc(restId);
            BigDecimal alreadyAllocatedNet = existing.stream()
                    .filter(s -> !"FAILED".equalsIgnoreCase(s.getStatus()))
                    .map(SellerSettlement::getNetAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal alreadyAllocatedComm = existing.stream()
                    .filter(s -> !"FAILED".equalsIgnoreCase(s.getStatus()))
                    .map(SellerSettlement::getCommissionAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal netToSettle = totalEarned.subtract(alreadyAllocatedNet).setScale(2, RoundingMode.HALF_UP);
            if (netToSettle.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal commForPeriod = totalComm.subtract(alreadyAllocatedComm).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal grossForPeriod = netToSettle.add(commForPeriod).setScale(2, RoundingMode.HALF_UP);

            Restaurant restaurant = restaurantRepository.findById(restId).orElse(null);
            if (restaurant == null) {
                continue;
            }

            SellerSettlement settlement = new SellerSettlement();
            settlement.setRestaurantId(restId);
            settlement.setSellerUserId(restaurant.getOwnerUserId());
            settlement.setPeriodStart(start);
            settlement.setPeriodEnd(end);
            settlement.setGrossAmount(grossForPeriod);
            settlement.setCommissionAmount(commForPeriod);
            settlement.setNetAmount(netToSettle);
            settlement.setStatus(isRouteLive() ? "READY_FOR_ROUTE_TRANSFER" : "PENDING_MANUAL_SETTLEMENT");
            created.add(settlementRepository.save(settlement));
        }

        auditService.record(adminId, "ADMIN", "GENERATE_SELLER_SETTLEMENTS", "FINANCE", "SELLER_SETTLEMENTS",
                "{\"count\":" + created.size() + "}", null);

        return created.stream().map(this::toSettlementDto).toList();
    }

    @Transactional
    public SellerSettlementDto markSellerSettlementPaid(String adminId, String settlementId, SettleActionRequest request) {
        SellerSettlement settlement = settlementRepository.findById(settlementId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SETTLEMENT_NOT_FOUND", "Settlement not found"));
        if ("SETTLED".equalsIgnoreCase(settlement.getStatus())) {
            return toSettlementDto(settlement);
        }
        String transferRef = (request != null && request.gatewayReferenceId() != null && !request.gatewayReferenceId().isBlank())
                ? request.gatewayReferenceId().trim()
                : "MANUAL-" + settlement.getId().substring(0, 8).toUpperCase(Locale.ROOT);
        settlement.setStatus("SETTLED");
        settlement.setGatewayTransferId(transferRef);
        settlement.setSettledAt(Instant.now());
        SellerSettlement saved = settlementRepository.save(settlement);

        FinancialLedgerEntry payoutEntry = new FinancialLedgerEntry();
        payoutEntry.setOrderId(findAnyOrderIdForRestaurant(saved.getRestaurantId()));
        payoutEntry.setEntryType("SELLER_SETTLEMENT_PAYOUT");
        payoutEntry.setBeneficiaryType("RESTAURANT");
        payoutEntry.setBeneficiaryId(saved.getRestaurantId());
        payoutEntry.setDirection("DEBIT");
        payoutEntry.setAmount(saved.getNetAmount());
        payoutEntry.setReferenceId(transferRef);
        ledgerRepository.save(payoutEntry);

        auditService.record(adminId, "ADMIN", "SETTLE_SELLER", "SELLER_SETTLEMENT", saved.getId(),
                "{\"transferId\":\"" + transferRef + "\"}", null);

        return toSettlementDto(saved);
    }

    @Transactional
    public List<DeliveryPayoutDto> generateDeliveryPayouts(String adminId, SettlementRunRequest request) {
        Instant end = request != null && request.periodEnd() != null ? request.periodEnd() : Instant.now();
        Instant start = request != null && request.periodStart() != null
                ? request.periodStart()
                : end.minus(7, ChronoUnit.DAYS);

        List<FinancialLedgerEntry> allEntries = ledgerRepository.findAll();
        Map<String, BigDecimal> grossByDriver = new LinkedHashMap<>();
        Map<String, BigDecimal> codByDriver = new LinkedHashMap<>();

        for (FinancialLedgerEntry entry : allEntries) {
            if (entry.getCreatedAt() != null && entry.getCreatedAt().isAfter(end)) {
                continue;
            }
            if (!"DELIVERY_PARTNER".equals(entry.getBeneficiaryType())) {
                continue;
            }
            if ("DELIVERY_EARNING".equals(entry.getEntryType())) {
                grossByDriver.merge(entry.getBeneficiaryId(), entry.getAmount(), BigDecimal::add);
            } else if ("COD_COLLECTION".equals(entry.getEntryType())) {
                codByDriver.merge(entry.getBeneficiaryId(), entry.getAmount(), BigDecimal::add);
            }
        }

        List<DeliveryPayout> created = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> entry : grossByDriver.entrySet()) {
            String driverId = entry.getKey();
            BigDecimal totalGross = entry.getValue();
            BigDecimal totalCod = codByDriver.getOrDefault(driverId, BigDecimal.ZERO);

            List<DeliveryPayout> existing = payoutRepository.findByDeliveryUserIdOrderByCreatedAtDesc(driverId);
            BigDecimal allocatedGross = existing.stream()
                    .filter(p -> !"FAILED".equalsIgnoreCase(p.getStatus()))
                    .map(DeliveryPayout::getGrossEarnings)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal allocatedCod = existing.stream()
                    .filter(p -> !"FAILED".equalsIgnoreCase(p.getStatus()))
                    .map(DeliveryPayout::getCodDeductions)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal grossDelta = totalGross.subtract(allocatedGross).setScale(2, RoundingMode.HALF_UP);
            if (grossDelta.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal codDelta = totalCod.subtract(allocatedCod).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal netPayout = grossDelta.subtract(codDelta).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

            DeliveryPayout payout = new DeliveryPayout();
            payout.setDeliveryUserId(driverId);
            payout.setPeriodStart(start);
            payout.setPeriodEnd(end);
            payout.setGrossEarnings(grossDelta);
            payout.setCodDeductions(codDelta);
            payout.setNetPayout(netPayout);
            payout.setStatus(isRazorpayXLive() ? "READY_FOR_RAZORPAYX" : "PENDING_MANUAL_PAYOUT");
            created.add(payoutRepository.save(payout));
        }

        auditService.record(adminId, "ADMIN", "GENERATE_DELIVERY_PAYOUTS", "FINANCE", "DELIVERY_PAYOUTS",
                "{\"count\":" + created.size() + "}", null);

        return created.stream().map(this::toPayoutDto).toList();
    }

    @Transactional
    public DeliveryPayoutDto markDeliveryPayoutPaid(String adminId, String payoutId, SettleActionRequest request) {
        DeliveryPayout payout = payoutRepository.findById(payoutId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYOUT_NOT_FOUND", "Payout not found"));
        if ("PAID".equalsIgnoreCase(payout.getStatus())) {
            return toPayoutDto(payout);
        }
        String payoutRef = (request != null && request.gatewayReferenceId() != null && !request.gatewayReferenceId().isBlank())
                ? request.gatewayReferenceId().trim()
                : "MANUAL-" + payout.getId().substring(0, 8).toUpperCase(Locale.ROOT);
        payout.setStatus("PAID");
        payout.setGatewayPayoutId(payoutRef);
        payout.setPaidAt(Instant.now());
        DeliveryPayout saved = payoutRepository.save(payout);

        auditService.record(adminId, "ADMIN", "PAY_DELIVERY_PARTNER", "DELIVERY_PAYOUT", saved.getId(),
                "{\"payoutId\":\"" + payoutRef + "\"}", null);

        return toPayoutDto(saved);
    }

    @Transactional(readOnly = true)
    public List<FinancialLedgerEntryDto> listAllLedger() {
        return ledgerRepository.findTop200ByOrderByCreatedAtDesc().stream().map(this::toLedgerDto).toList();
    }

    @Transactional(readOnly = true)
    public List<FinancialLedgerEntryDto> listSellerLedger(String sellerUserId) {
        Set<String> restaurantIds = restaurantRepository.findByOwnerUserIdOrderByCreatedAtDesc(sellerUserId).stream()
                .map(Restaurant::getId)
                .collect(java.util.stream.Collectors.toSet());
        return ledgerRepository.findTop200ByOrderByCreatedAtDesc().stream()
                .filter(e -> "RESTAURANT".equals(e.getBeneficiaryType()) && restaurantIds.contains(e.getBeneficiaryId()))
                .map(this::toLedgerDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FinancialLedgerEntryDto> listDeliveryLedger(String driverUserId) {
        return ledgerRepository.findByBeneficiaryTypeAndBeneficiaryIdOrderByCreatedAtDesc("DELIVERY_PARTNER", driverUserId)
                .stream()
                .map(this::toLedgerDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SellerSettlementDto> listAllSettlements() {
        return settlementRepository.findAllByOrderByCreatedAtDesc().stream().map(this::toSettlementDto).toList();
    }

    @Transactional(readOnly = true)
    public List<SellerSettlementDto> listSellerSettlements(String sellerUserId) {
        return settlementRepository.findBySellerUserIdOrderByCreatedAtDesc(sellerUserId).stream()
                .map(this::toSettlementDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DeliveryPayoutDto> listAllPayouts() {
        return payoutRepository.findAllByOrderByCreatedAtDesc().stream().map(this::toPayoutDto).toList();
    }

    @Transactional(readOnly = true)
    public List<DeliveryPayoutDto> listDeliveryPayouts(String driverUserId) {
        return payoutRepository.findByDeliveryUserIdOrderByCreatedAtDesc(driverUserId).stream()
                .map(this::toPayoutDto)
                .toList();
    }

    private String findAnyOrderIdForRestaurant(String restaurantId) {
        return ledgerRepository.findByBeneficiaryTypeAndBeneficiaryIdOrderByCreatedAtDesc("RESTAURANT", restaurantId)
                .stream()
                .findFirst()
                .map(FinancialLedgerEntry::getOrderId)
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NO_LEDGER_ORDERS",
                        "No order ledger entries found for restaurant"));
    }

    private BigDecimal sumByType(List<FinancialLedgerEntry> entries, String entryType) {
        return entries.stream()
                .filter(e -> entryType.equals(e.getEntryType()))
                .map(FinancialLedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private FinancialLedgerEntryDto toLedgerDto(FinancialLedgerEntry entry) {
        return new FinancialLedgerEntryDto(
                entry.getId(),
                entry.getOrderId(),
                entry.getPaymentId(),
                entry.getEntryType(),
                entry.getBeneficiaryType(),
                entry.getBeneficiaryId(),
                entry.getDirection(),
                entry.getAmount(),
                entry.getReferenceId(),
                entry.getCreatedAt()
        );
    }

    private SellerSettlementDto toSettlementDto(SellerSettlement s) {
        String restName = restaurantRepository.findById(s.getRestaurantId())
                .map(Restaurant::getName)
                .orElse("");
        return new SellerSettlementDto(
                s.getId(),
                s.getRestaurantId(),
                restName,
                s.getSellerUserId(),
                s.getPeriodStart(),
                s.getPeriodEnd(),
                s.getGrossAmount(),
                s.getCommissionAmount(),
                s.getNetAmount(),
                s.getStatus(),
                s.getGatewayTransferId(),
                s.getSettledAt(),
                s.getCreatedAt()
        );
    }

    private DeliveryPayoutDto toPayoutDto(DeliveryPayout p) {
        String name = userRepository.findById(p.getDeliveryUserId())
                .map(User::getName)
                .orElse("");
        return new DeliveryPayoutDto(
                p.getId(),
                p.getDeliveryUserId(),
                name,
                p.getPeriodStart(),
                p.getPeriodEnd(),
                p.getGrossEarnings(),
                p.getCodDeductions(),
                p.getNetPayout(),
                p.getStatus(),
                p.getGatewayPayoutId(),
                p.getPaidAt(),
                p.getCreatedAt()
        );
    }
}
