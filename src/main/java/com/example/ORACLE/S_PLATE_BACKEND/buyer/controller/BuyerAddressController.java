package com.example.ORACLE.S_PLATE_BACKEND.buyer.controller;

import com.example.ORACLE.S_PLATE_BACKEND.buyer.dto.BuyerAddressDto;
import com.example.ORACLE.S_PLATE_BACKEND.buyer.dto.CreateAddressRequest;
import com.example.ORACLE.S_PLATE_BACKEND.buyer.service.BuyerAddressService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/buyer/addresses")
@PreAuthorize("hasRole('BUYER')")
public class BuyerAddressController {

    private final BuyerAddressService addressService;

    public BuyerAddressController(BuyerAddressService addressService) {
        this.addressService = addressService;
    }

    @GetMapping
    public List<BuyerAddressDto> list(Authentication auth) {
        return addressService.listAddresses(auth.getName());
    }

    @PostMapping
    public ResponseEntity<BuyerAddressDto> create(@Valid @RequestBody CreateAddressRequest request,
                                                Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(addressService.createAddress(auth.getName(), request));
    }

    @DeleteMapping("/{addressId}")
    public ResponseEntity<Void> delete(@PathVariable String addressId, Authentication auth) {
        addressService.deleteAddress(auth.getName(), addressId);
        return ResponseEntity.noContent().build();
    }
}
