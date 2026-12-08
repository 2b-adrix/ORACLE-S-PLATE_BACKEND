package com.example.ORACLE.S_PLATE_BACKEND.tracking.dto;

import java.time.Instant;
import java.util.List;

public record DriverLocationResponse(
        String driverUserId,
        Double lat,
        Double lng,
        Instant updatedAt,
        List<String> activeOrderIds
) {}
