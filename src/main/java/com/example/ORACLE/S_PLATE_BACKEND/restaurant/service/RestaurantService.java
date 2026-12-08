package com.example.ORACLE.S_PLATE_BACKEND.restaurant.service;

import com.example.ORACLE.S_PLATE_BACKEND.cities.City;
import com.example.ORACLE.S_PLATE_BACKEND.cities.CityRepository;
import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.User;
import com.example.ORACLE.S_PLATE_BACKEND.identity.*;
import com.example.ORACLE.S_PLATE_BACKEND.repository.UserRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.*;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.CreateRestaurantRequest;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.RestaurantDto;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.UpdateRestaurantRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class RestaurantService {

    private final RestaurantRepository restaurantRepository;
    private final CityRepository cityRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final SellerProfileRepository sellerProfileRepository;
    private final AuditService auditService;

    public RestaurantService(RestaurantRepository restaurantRepository,
                             CityRepository cityRepository,
                             UserRepository userRepository,
                             UserRoleRepository userRoleRepository,
                             SellerProfileRepository sellerProfileRepository,
                             AuditService auditService) {
        this.restaurantRepository = restaurantRepository;
        this.cityRepository = cityRepository;
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.sellerProfileRepository = sellerProfileRepository;
        this.auditService = auditService;
    }

    public List<RestaurantDto> listBuyerRestaurants(String cityId, String query) {
        List<Restaurant> base = (cityId != null && !cityId.isBlank())
                ? restaurantRepository.findByCityIdAndApprovalStatusAndIsOnlineTrueOrderByNameAsc(cityId.trim(), "APPROVED")
                : restaurantRepository.findByApprovalStatusAndIsOnlineTrueOrderByNameAsc("APPROVED");

        Map<String, String> cityNames = cityNameMap();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return base.stream()
                .filter(r -> q.isEmpty()
                        || containsIgnoreCase(r.getName(), q)
                        || containsIgnoreCase(r.getDescription(), q)
                        || containsIgnoreCase(r.getAddress(), q))
                .map(r -> toDto(r, cityNames.getOrDefault(r.getCityId(), "")))
                .toList();
    }

    public RestaurantDto getRestaurantDto(String restaurantId) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Restaurant not found"));
        String cityName = cityRepository.findById(restaurant.getCityId()).map(City::getName).orElse("");
        return toDto(restaurant, cityName);
    }

    public List<RestaurantDto> listSellerRestaurants(String sellerUserId) {
        Map<String, String> cityNames = cityNameMap();
        return restaurantRepository.findByOwnerUserIdOrderByCreatedAtDesc(sellerUserId).stream()
                .map(r -> toDto(r, cityNames.getOrDefault(r.getCityId(), "")))
                .toList();
    }

    @Transactional
    public RestaurantDto createSellerRestaurant(String sellerUserId, CreateRestaurantRequest request) {
        City city = cityRepository.findById(request.cityId().trim())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CITY_NOT_FOUND", "Selected city does not exist"));
        if (!Boolean.TRUE.equals(city.getIsActive())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CITY_INACTIVE", "Service is not active in " + city.getName());
        }

        Restaurant restaurant = new Restaurant();
        restaurant.setOwnerUserId(sellerUserId);
        restaurant.setCityId(city.getId());
        restaurant.setName(request.name().trim());
        restaurant.setDescription(request.description() != null ? request.description().trim() : null);
        restaurant.setAddress(request.address().trim());
        restaurant.setLat(request.lat());
        restaurant.setLng(request.lng());
        restaurant.setPhone(request.phone() != null ? request.phone().trim() : null);
        if (request.openingTime() != null && !request.openingTime().isBlank()) {
            restaurant.setOpeningTime(request.openingTime().trim());
        }
        if (request.closingTime() != null && !request.closingTime().isBlank()) {
            restaurant.setClosingTime(request.closingTime().trim());
        }
        restaurant.setDocumentUrl(request.documentUrl() != null ? request.documentUrl().trim() : null);
        restaurant.setApprovalStatus("PENDING");
        restaurant.setIsOnline(false);
        restaurant.setUpdatedAt(Instant.now());

        return toDto(restaurantRepository.save(restaurant), city.getName());
    }

    @Transactional
    public RestaurantDto updateSellerRestaurant(String sellerUserId, String restaurantId, UpdateRestaurantRequest request) {
        Restaurant restaurant = requireOwnedRestaurant(sellerUserId, restaurantId);
        if (request.name() != null && !request.name().isBlank()) {
            restaurant.setName(request.name().trim());
        }
        if (request.description() != null) {
            restaurant.setDescription(request.description().trim());
        }
        if (request.cityId() != null && !request.cityId().isBlank()) {
            City city = cityRepository.findById(request.cityId().trim())
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CITY_NOT_FOUND", "Selected city does not exist"));
            restaurant.setCityId(city.getId());
        }
        if (request.address() != null && !request.address().isBlank()) {
            restaurant.setAddress(request.address().trim());
        }
        if (request.lat() != null) {
            restaurant.setLat(request.lat());
        }
        if (request.lng() != null) {
            restaurant.setLng(request.lng());
        }
        if (request.phone() != null) {
            restaurant.setPhone(request.phone().trim());
        }
        if (request.openingTime() != null && !request.openingTime().isBlank()) {
            restaurant.setOpeningTime(request.openingTime().trim());
        }
        if (request.closingTime() != null && !request.closingTime().isBlank()) {
            restaurant.setClosingTime(request.closingTime().trim());
        }
        if (request.documentUrl() != null) {
            restaurant.setDocumentUrl(request.documentUrl().trim());
        }
        restaurant.setUpdatedAt(Instant.now());
        Restaurant saved = restaurantRepository.save(restaurant);
        String cityName = cityRepository.findById(saved.getCityId()).map(City::getName).orElse("");
        return toDto(saved, cityName);
    }

    @Transactional
    public RestaurantDto toggleOnlineStatus(String sellerUserId, String restaurantId, boolean isOnline) {
        Restaurant restaurant = requireOwnedRestaurant(sellerUserId, restaurantId);
        if (isOnline && !"APPROVED".equalsIgnoreCase(restaurant.getApprovalStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "RESTAURANT_NOT_APPROVED",
                    "Restaurant must be approved by an administrator before going online");
        }
        restaurant.setIsOnline(isOnline);
        restaurant.setUpdatedAt(Instant.now());
        Restaurant saved = restaurantRepository.save(restaurant);
        String cityName = cityRepository.findById(saved.getCityId()).map(City::getName).orElse("");
        return toDto(saved, cityName);
    }

    public List<RestaurantDto> adminListRestaurants(String status, String cityId) {
        Map<String, String> cityNames = cityNameMap();
        return restaurantRepository.findAll().stream()
                .filter(r -> status == null || status.isBlank() || status.equalsIgnoreCase(r.getApprovalStatus()))
                .filter(r -> cityId == null || cityId.isBlank() || cityId.equals(r.getCityId()))
                .map(r -> toDto(r, cityNames.getOrDefault(r.getCityId(), "")))
                .toList();
    }

    @Transactional
    public RestaurantDto adminApproveRestaurant(String adminId, String restaurantId, String ipAddress) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Restaurant not found"));
        restaurant.setApprovalStatus("APPROVED");
        restaurant.setUpdatedAt(Instant.now());
        Restaurant saved = restaurantRepository.save(restaurant);

        // Ensure owner's SELLER role and SellerProfile KYC are approved
        userRoleRepository.findByUserIdAndRole(restaurant.getOwnerUserId(), RoleType.SELLER.name())
                .ifPresent(role -> {
                    if (!RoleApprovalStatus.APPROVED.name().equalsIgnoreCase(role.getApprovalStatus())) {
                        role.setApprovalStatus(RoleApprovalStatus.APPROVED.name());
                        role.setApprovedBy(adminId);
                        role.setApprovedAt(Instant.now());
                        userRoleRepository.save(role);
                    }
                });
        sellerProfileRepository.findById(restaurant.getOwnerUserId()).ifPresent(profile -> {
            if (!"APPROVED".equalsIgnoreCase(profile.getKycStatus())) {
                profile.setKycStatus("APPROVED");
                sellerProfileRepository.save(profile);
            }
        });
        userRepository.findById(restaurant.getOwnerUserId()).ifPresent(owner -> {
            if ("seller".equalsIgnoreCase(owner.getRole()) || "seller_pending".equalsIgnoreCase(owner.getRole())) {
                owner.setRole("seller");
                owner.setStatus("approved");
                owner.setUpdatedAt(Instant.now());
                userRepository.save(owner);
            }
        });

        auditService.record(adminId, "ADMIN", "APPROVE_RESTAURANT", "RESTAURANT", restaurantId,
                "{\"ownerUserId\":\"" + restaurant.getOwnerUserId() + "\"}", ipAddress);
        String cityName = cityRepository.findById(saved.getCityId()).map(City::getName).orElse("");
        return toDto(saved, cityName);
    }

    @Transactional
    public RestaurantDto adminRejectRestaurant(String adminId, String restaurantId, String reason, String ipAddress) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Restaurant not found"));
        restaurant.setApprovalStatus("REJECTED");
        restaurant.setIsOnline(false);
        restaurant.setUpdatedAt(Instant.now());
        Restaurant saved = restaurantRepository.save(restaurant);

        auditService.record(adminId, "ADMIN", "REJECT_RESTAURANT", "RESTAURANT", restaurantId,
                "{\"reason\":\"" + (reason != null ? reason.replace("\"", "'") : "") + "\"}", ipAddress);
        String cityName = cityRepository.findById(saved.getCityId()).map(City::getName).orElse("");
        return toDto(saved, cityName);
    }

    public Restaurant requireOwnedRestaurant(String sellerUserId, String restaurantId) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Restaurant not found"));
        if (!sellerUserId.equals(restaurant.getOwnerUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_RESTAURANT_OWNER", "You do not own this restaurant");
        }
        return restaurant;
    }

    private Map<String, String> cityNameMap() {
        return cityRepository.findAll().stream()
                .collect(Collectors.toMap(City::getId, City::getName, (a, b) -> a));
    }

    private boolean containsIgnoreCase(String value, String lowerQuery) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }

    public RestaurantDto toDto(Restaurant r, String cityName) {
        return new RestaurantDto(
                r.getId(),
                r.getOwnerUserId(),
                r.getCityId(),
                cityName,
                r.getName(),
                r.getDescription(),
                r.getAddress(),
                r.getLat(),
                r.getLng(),
                r.getPhone(),
                r.getOpeningTime(),
                r.getClosingTime(),
                r.getApprovalStatus(),
                r.getIsOnline(),
                r.getCommissionRate(),
                r.getDocumentUrl(),
                r.getCreatedAt()
        );
    }
}
