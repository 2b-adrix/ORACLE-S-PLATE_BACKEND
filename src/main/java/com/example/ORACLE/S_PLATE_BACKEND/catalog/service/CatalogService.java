package com.example.ORACLE.S_PLATE_BACKEND.catalog.service;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.FoodItemDto;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.MenuCategoryDto;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.UpsertCategoryRequest;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.UpsertFoodItemRequest;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import com.example.ORACLE.S_PLATE_BACKEND.entity.FoodItem;
import com.example.ORACLE.S_PLATE_BACKEND.repository.FoodItemRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.MenuCategory;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.MenuCategoryRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.Restaurant;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.RestaurantRepository;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.dto.RestaurantDetailDto;
import com.example.ORACLE.S_PLATE_BACKEND.restaurant.service.RestaurantService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CatalogService {

    private final FoodItemRepository foodItemRepository;
    private final RestaurantRepository restaurantRepository;
    private final MenuCategoryRepository menuCategoryRepository;
    private final RestaurantService restaurantService;
    private final MediaStorageService mediaStorageService;

    public CatalogService(FoodItemRepository foodItemRepository,
                          RestaurantRepository restaurantRepository,
                          MenuCategoryRepository menuCategoryRepository,
                          RestaurantService restaurantService,
                          MediaStorageService mediaStorageService) {
        this.foodItemRepository = foodItemRepository;
        this.restaurantRepository = restaurantRepository;
        this.menuCategoryRepository = menuCategoryRepository;
        this.restaurantService = restaurantService;
        this.mediaStorageService = mediaStorageService;
    }

    public RestaurantDetailDto getBuyerRestaurantDetails(String restaurantId) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Restaurant not found"));
        List<MenuCategoryDto> categories = menuCategoryRepository.findByRestaurantIdAndIsActiveTrueOrderByDisplayOrderAscNameAsc(restaurantId)
                .stream()
                .map(this::toCategoryDto)
                .toList();
        List<FoodItemDto> items = foodItemRepository.findByRestaurantIdAndIsAvailableTrue(restaurantId)
                .stream()
                .map(f -> toFoodItemDto(f, restaurant.getName()))
                .toList();
        return new RestaurantDetailDto(restaurantService.getRestaurantDto(restaurantId), categories, items);
    }

    public List<FoodItemDto> searchBuyerMenu(String cityId, String query, String category) {
        List<Restaurant> openRestaurants = (cityId != null && !cityId.isBlank())
                ? restaurantRepository.findByCityIdAndApprovalStatusAndIsOnlineTrueOrderByNameAsc(cityId.trim(), "APPROVED")
                : restaurantRepository.findByApprovalStatusAndIsOnlineTrueOrderByNameAsc("APPROVED");

        Map<String, Restaurant> restaurantById = openRestaurants.stream()
                .collect(Collectors.toMap(Restaurant::getId, r -> r, (a, b) -> a));
        Set<String> openIds = restaurantById.keySet();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String cat = category == null ? "" : category.trim().toLowerCase(Locale.ROOT);

        return foodItemRepository.findAll().stream()
                .filter(f -> Boolean.TRUE.equals(f.getIsAvailable()))
                .filter(f -> f.getRestaurantId() != null && openIds.contains(f.getRestaurantId()))
                .filter(f -> q.isEmpty()
                        || containsIgnoreCase(f.getName(), q)
                        || containsIgnoreCase(f.getDescription(), q)
                        || containsIgnoreCase(f.getCategory(), q))
                .filter(f -> cat.isEmpty() || containsIgnoreCase(f.getCategory(), cat))
                .map(f -> toFoodItemDto(f, restaurantById.get(f.getRestaurantId()).getName()))
                .toList();
    }

    public FoodItemDto getFoodItem(String foodItemId) {
        FoodItem item = foodItemRepository.findById(foodItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND", "Food item not found"));
        String restName = item.getRestaurantId() != null
                ? restaurantRepository.findById(item.getRestaurantId()).map(Restaurant::getName).orElse("")
                : "";
        return toFoodItemDto(item, restName);
    }

    public RestaurantDetailDto getSellerRestaurantMenu(String sellerUserId, String restaurantId) {
        Restaurant restaurant = restaurantService.requireOwnedRestaurant(sellerUserId, restaurantId);
        List<MenuCategoryDto> categories = menuCategoryRepository.findByRestaurantIdOrderByDisplayOrderAscNameAsc(restaurantId)
                .stream()
                .map(this::toCategoryDto)
                .toList();
        List<FoodItemDto> items = foodItemRepository.findByRestaurantId(restaurantId)
                .stream()
                .map(f -> toFoodItemDto(f, restaurant.getName()))
                .toList();
        return new RestaurantDetailDto(restaurantService.getRestaurantDto(restaurantId), categories, items);
    }

    @Transactional
    public MenuCategoryDto createCategory(String sellerUserId, String restaurantId, UpsertCategoryRequest request) {
        restaurantService.requireOwnedRestaurant(sellerUserId, restaurantId);
        MenuCategory category = new MenuCategory();
        category.setRestaurantId(restaurantId);
        category.setName(request.name().trim());
        category.setDisplayOrder(request.displayOrder() != null ? request.displayOrder() : 0);
        category.setIsActive(request.isActive() != null ? request.isActive() : true);
        return toCategoryDto(menuCategoryRepository.save(category));
    }

    @Transactional
    public FoodItemDto createFoodItem(String sellerUserId, String restaurantId, UpsertFoodItemRequest request) {
        Restaurant restaurant = restaurantService.requireOwnedRestaurant(sellerUserId, restaurantId);
        String resolvedCategoryId = validateCategoryOwnership(restaurantId, request.categoryId());

        FoodItem item = new FoodItem();
        item.setRestaurantId(restaurantId);
        item.setSellerId(sellerUserId);
        item.setCategoryId(resolvedCategoryId);
        item.setCategory(request.category() != null && !request.category().isBlank() ? request.category().trim() : "General");
        item.setName(request.name().trim());
        item.setDescription(request.description() != null ? request.description().trim() : "");
        item.setPrice(request.price());
        item.setImageUrl(request.imageUrl() != null ? request.imageUrl().trim() : "");
        item.setIsVeg(request.isVeg() != null ? request.isVeg() : true);
        item.setIsAvailable(request.isAvailable() != null ? request.isAvailable() : true);
        item.setRating(0f);
        item.setReviewCount(0);
        item.setCreatedAt(Instant.now());
        item.setUpdatedAt(Instant.now());

        return toFoodItemDto(foodItemRepository.save(item), restaurant.getName());
    }

    @Transactional
    public FoodItemDto updateFoodItem(String sellerUserId, String foodItemId, UpsertFoodItemRequest request) {
        FoodItem item = requireOwnedFoodItem(sellerUserId, foodItemId);
        String resolvedCategoryId = validateCategoryOwnership(item.getRestaurantId(), request.categoryId());

        item.setName(request.name().trim());
        item.setDescription(request.description() != null ? request.description().trim() : "");
        item.setPrice(request.price());
        if (request.imageUrl() != null) {
            item.setImageUrl(request.imageUrl().trim());
        }
        if (resolvedCategoryId != null) {
            item.setCategoryId(resolvedCategoryId);
        }
        if (request.category() != null && !request.category().isBlank()) {
            item.setCategory(request.category().trim());
        }
        if (request.isVeg() != null) {
            item.setIsVeg(request.isVeg());
        }
        if (request.isAvailable() != null) {
            item.setIsAvailable(request.isAvailable());
        }
        item.setUpdatedAt(Instant.now());

        String restName = item.getRestaurantId() != null
                ? restaurantRepository.findById(item.getRestaurantId()).map(Restaurant::getName).orElse("")
                : "";
        return toFoodItemDto(foodItemRepository.save(item), restName);
    }

    @Transactional
    public FoodItemDto setAvailability(String sellerUserId, String foodItemId, boolean isAvailable) {
        FoodItem item = requireOwnedFoodItem(sellerUserId, foodItemId);
        item.setIsAvailable(isAvailable);
        item.setUpdatedAt(Instant.now());
        String restName = item.getRestaurantId() != null
                ? restaurantRepository.findById(item.getRestaurantId()).map(Restaurant::getName).orElse("")
                : "";
        return toFoodItemDto(foodItemRepository.save(item), restName);
    }

    @Transactional
    public void deleteFoodItem(String sellerUserId, String foodItemId) {
        FoodItem item = requireOwnedFoodItem(sellerUserId, foodItemId);
        String imageUrl = item.getImageUrl();
        foodItemRepository.delete(item);
        if (imageUrl != null && !imageUrl.isBlank()) {
            mediaStorageService.deleteManagedMedia(imageUrl);
        }
    }

    private FoodItem requireOwnedFoodItem(String sellerUserId, String foodItemId) {
        FoodItem item = foodItemRepository.findById(foodItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FOOD_ITEM_NOT_FOUND", "Food item not found"));
        if (item.getRestaurantId() != null) {
            restaurantService.requireOwnedRestaurant(sellerUserId, item.getRestaurantId());
        } else if (!sellerUserId.equals(item.getSellerId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_ITEM_OWNER", "You do not own this menu item");
        }
        return item;
    }

    private String validateCategoryOwnership(String restaurantId, String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            return null;
        }
        MenuCategory cat = menuCategoryRepository.findById(categoryId.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_NOT_FOUND", "Menu category not found"));
        if (!restaurantId.equals(cat.getRestaurantId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_RESTAURANT_MISMATCH",
                    "Menu category does not belong to this restaurant");
        }
        return cat.getId();
    }

    private boolean containsIgnoreCase(String value, String lowerQuery) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }

    public MenuCategoryDto toCategoryDto(MenuCategory category) {
        return new MenuCategoryDto(
                category.getId(),
                category.getRestaurantId(),
                category.getName(),
                category.getDisplayOrder(),
                category.getIsActive()
        );
    }

    public FoodItemDto toFoodItemDto(FoodItem item, String restaurantName) {
        return new FoodItemDto(
                item.getId(),
                item.getRestaurantId(),
                restaurantName,
                item.getSellerId(),
                item.getCategoryId(),
                item.getCategory(),
                item.getName(),
                item.getDescription(),
                item.getPrice(),
                item.getImageUrl(),
                item.getIsVeg(),
                item.getIsAvailable(),
                item.getRating(),
                item.getReviewCount()
        );
    }
}
