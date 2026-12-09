package com.example.ORACLE.S_PLATE_BACKEND.security.ratelimit;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RateLimitBucketRepository extends JpaRepository<RateLimitBucket, String> {
}
