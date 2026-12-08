package com.example.ORACLE.S_PLATE_BACKEND.cities;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/cities")
public class CityController {

    private final CityRepository cityRepository;

    public CityController(CityRepository cityRepository) {
        this.cityRepository = cityRepository;
    }

    @GetMapping("/active")
    public List<City> getActiveCities() {
        return cityRepository.findByIsActiveTrueOrderByNameAsc();
    }
}
