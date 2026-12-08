package com.example.ORACLE.S_PLATE_BACKEND.cities;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CityRepository extends JpaRepository<City, String> {
    List<City> findAllByOrderByNameAsc();
    List<City> findByIsActiveTrueOrderByNameAsc();
    Optional<City> findByNameIgnoreCase(String name);
}
