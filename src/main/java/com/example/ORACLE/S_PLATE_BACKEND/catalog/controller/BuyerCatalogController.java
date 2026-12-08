package com.example.ORACLE.S_PLATE_BACKEND.catalog.controller;

import com.example.ORACLE.S_PLATE_BACKEND.catalog.dto.FoodItemDto;
import com.example.ORACLE.S_PLATE_BACKEND.catalog.service.CatalogService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/menu")
public class BuyerCatalogController {

    private final CatalogService catalogService;

    public BuyerCatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/search")
    public List<FoodItemDto> search(@RequestParam(required = false) String cityId,
                                    @RequestParam(required = false) String q,
                                    @RequestParam(required = false) String category) {
        return catalogService.searchBuyerMenu(cityId, q, category);
    }

    @GetMapping("/{foodItemId}")
    public FoodItemDto getFoodItem(@PathVariable String foodItemId) {
        return catalogService.getFoodItem(foodItemId);
    }
}
