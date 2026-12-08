package com.example.ORACLE.S_PLATE_BACKEND.buyer.service;

import com.example.ORACLE.S_PLATE_BACKEND.buyer.BuyerAddress;
import com.example.ORACLE.S_PLATE_BACKEND.buyer.BuyerAddressRepository;
import com.example.ORACLE.S_PLATE_BACKEND.buyer.dto.BuyerAddressDto;
import com.example.ORACLE.S_PLATE_BACKEND.buyer.dto.CreateAddressRequest;
import com.example.ORACLE.S_PLATE_BACKEND.cities.City;
import com.example.ORACLE.S_PLATE_BACKEND.cities.CityRepository;
import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class BuyerAddressService {

    private final BuyerAddressRepository addressRepository;
    private final CityRepository cityRepository;

    public BuyerAddressService(BuyerAddressRepository addressRepository, CityRepository cityRepository) {
        this.addressRepository = addressRepository;
        this.cityRepository = cityRepository;
    }

    public List<BuyerAddressDto> listAddresses(String userId) {
        Map<String, String> cityNames = cityRepository.findAll().stream()
                .collect(Collectors.toMap(City::getId, City::getName, (a, b) -> a));
        return addressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(userId).stream()
                .map(a -> toDto(a, cityNames.getOrDefault(a.getCityId(), "")))
                .toList();
    }

    @Transactional
    public BuyerAddressDto createAddress(String userId, CreateAddressRequest request) {
        String cityId = request.cityId();
        String cityName = "";
        Double lat = request.lat();
        Double lng = request.lng();

        if (cityId != null && !cityId.isBlank()) {
            City city = cityRepository.findById(cityId.trim())
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CITY_NOT_FOUND", "City not found"));
            cityId = city.getId();
            cityName = city.getName();
            if (lat == null) lat = city.getCenterLat();
            if (lng == null) lng = city.getCenterLng();
        }

        List<BuyerAddress> existing = addressRepository.findByUserIdOrderByIsDefaultDescCreatedAtDesc(userId);
        boolean shouldDefault = Boolean.TRUE.equals(request.isDefault()) || existing.isEmpty();
        if (shouldDefault) {
            for (BuyerAddress addr : existing) {
                if (Boolean.TRUE.equals(addr.getIsDefault())) {
                    addr.setIsDefault(false);
                }
            }
            addressRepository.saveAll(existing);
        }

        BuyerAddress address = new BuyerAddress();
        address.setUserId(userId);
        address.setCityId(cityId);
        address.setLabel(request.label().trim());
        address.setAddressLine(request.addressLine().trim());
        address.setLandmark(request.landmark() != null ? request.landmark().trim() : null);
        address.setLat(lat);
        address.setLng(lng);
        address.setIsDefault(shouldDefault);

        return toDto(addressRepository.save(address), cityName);
    }

    @Transactional
    public void deleteAddress(String userId, String addressId) {
        BuyerAddress address = addressRepository.findById(addressId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND", "Address not found"));
        if (!userId.equals(address.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this address");
        }
        addressRepository.delete(address);
    }

    public BuyerAddress requireOwnedAddress(String userId, String addressId) {
        BuyerAddress address = addressRepository.findById(addressId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND", "Address not found"));
        if (!userId.equals(address.getUserId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not own this address");
        }
        return address;
    }

    private BuyerAddressDto toDto(BuyerAddress a, String cityName) {
        return new BuyerAddressDto(
                a.getId(),
                a.getCityId(),
                cityName,
                a.getLabel(),
                a.getAddressLine(),
                a.getLandmark(),
                a.getLat(),
                a.getLng(),
                a.getIsDefault(),
                a.getCreatedAt()
        );
    }
}
