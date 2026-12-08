package com.example.ORACLE.S_PLATE_BACKEND.cities;

import com.example.ORACLE.S_PLATE_BACKEND.common.audit.AuditService;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/cities")
@PreAuthorize("hasRole('ADMIN')")
public class AdminCityV1Controller {

    public record CreateCityRequest(
            @NotBlank String name,
            @NotBlank String state,
            String country,
            @NotNull Double centerLat,
            @NotNull Double centerLng,
            Boolean isActive
    ) {}

    private final CityRepository cityRepository;
    private final AuditService auditService;

    public AdminCityV1Controller(CityRepository cityRepository, AuditService auditService) {
        this.cityRepository = cityRepository;
        this.auditService = auditService;
    }

    @GetMapping
    public List<City> listAllCities() {
        return cityRepository.findAllByOrderByNameAsc();
    }

    @PostMapping
    public ResponseEntity<City> createCity(@Valid @RequestBody CreateCityRequest request, Authentication auth) {
        String cleanName = request.name().trim();
        if (cityRepository.findByNameIgnoreCase(cleanName).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "CITY_EXISTS", "City already exists: " + cleanName);
        }
        City city = new City();
        city.setName(cleanName);
        city.setState(request.state().trim());
        city.setCountry(request.country() != null && !request.country().isBlank() ? request.country().trim() : "India");
        city.setCenterLat(request.centerLat());
        city.setCenterLng(request.centerLng());
        city.setIsActive(request.isActive() != null ? request.isActive() : true);
        city.setCreatedAt(Instant.now());
        City saved = cityRepository.save(city);
        auditService.record(auth.getName(), "ADMIN", "CITY_CREATED", "CITY", saved.getId(),
                "{\"name\":\"" + cleanName.replace("\"", "") + "\"}", null);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PatchMapping("/{cityId}/status")
    public City toggleCityStatus(@PathVariable String cityId,
                                 @RequestBody Map<String, Boolean> body,
                                 Authentication auth) {
        Boolean isActive = body != null ? body.get("isActive") : null;
        if (isActive == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_ACTIVE_FLAG", "isActive boolean is required");
        }
        City city = cityRepository.findById(cityId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CITY_NOT_FOUND", "City not found"));
        city.setIsActive(isActive);
        City saved = cityRepository.save(city);
        auditService.record(auth.getName(), "ADMIN", "CITY_STATUS_UPDATED", "CITY", saved.getId(),
                "{\"isActive\":" + isActive + "}", null);
        return saved;
    }
}
