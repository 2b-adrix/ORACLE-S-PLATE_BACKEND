package com.example.ORACLE.S_PLATE_BACKEND.security.ratelimit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RateLimitService {

    public record RateLimitDecision(boolean allowed, int remaining, long retryAfterSeconds) {}

    private final RateLimitBucketRepository bucketRepository;
    private final TransactionTemplate transactionTemplate;
    private final ConcurrentHashMap<String, Object> keyLocks = new ConcurrentHashMap<>();

    @Value("${app.rate-limit.enabled:true}")
    private boolean enabled;

    @Value("${app.rate-limit.window-seconds:60}")
    private long defaultWindowSeconds;

    public RateLimitService(RateLimitBucketRepository bucketRepository,
                            PlatformTransactionManager transactionManager) {
        this.bucketRepository = bucketRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public RateLimitDecision checkAndConsume(String rawKey, int maxAttempts) {
        return checkAndConsume(rawKey, maxAttempts, defaultWindowSeconds);
    }

    public RateLimitDecision checkAndConsume(String rawKey, int maxAttempts, long windowSeconds) {
        if (!enabled || maxAttempts <= 0) {
            return new RateLimitDecision(true, Math.max(0, maxAttempts), 0L);
        }
        String key = normalizeKey(rawKey);
        long safeWindow = Math.max(1L, windowSeconds);
        Object lock = keyLocks.computeIfAbsent(key, k -> new Object());
        synchronized (lock) {
            try {
                return transactionTemplate.execute(status -> consumeInDb(key, maxAttempts, safeWindow));
            } catch (DataIntegrityViolationException concurrentInsertEx) {
                return transactionTemplate.execute(status -> consumeInDb(key, maxAttempts, safeWindow));
            }
        }
    }

    private RateLimitDecision consumeInDb(String key, int maxAttempts, long windowSeconds) {
        Instant now = Instant.now();
        RateLimitBucket bucket = bucketRepository.findById(key).orElse(null);

        if (bucket == null) {
            bucket = new RateLimitBucket();
            bucket.setBucketKey(key);
            bucket.setWindowStart(now);
            bucket.setAttemptCount(1);
            bucket.setBlockedUntil(null);
            bucketRepository.save(bucket);
            return new RateLimitDecision(true, Math.max(0, maxAttempts - 1), 0L);
        }

        if (bucket.getBlockedUntil() != null && bucket.getBlockedUntil().isAfter(now)) {
            long retryAfter = Math.max(1L, Duration.between(now, bucket.getBlockedUntil()).getSeconds() + 1);
            return new RateLimitDecision(false, 0, retryAfter);
        }

        Instant windowEnd = bucket.getWindowStart().plusSeconds(windowSeconds);
        if (!now.isBefore(windowEnd)) {
            bucket.setWindowStart(now);
            bucket.setAttemptCount(1);
            bucket.setBlockedUntil(null);
            bucketRepository.save(bucket);
            return new RateLimitDecision(true, Math.max(0, maxAttempts - 1), 0L);
        }

        int nextCount = bucket.getAttemptCount() + 1;
        bucket.setAttemptCount(nextCount);
        if (nextCount > maxAttempts) {
            bucket.setBlockedUntil(windowEnd);
            bucketRepository.save(bucket);
            long retryAfter = Math.max(1L, Duration.between(now, windowEnd).getSeconds() + 1);
            return new RateLimitDecision(false, 0, retryAfter);
        }

        bucketRepository.save(bucket);
        return new RateLimitDecision(true, Math.max(0, maxAttempts - nextCount), 0L);
    }

    private String normalizeKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return "anonymous";
        }
        String trimmed = rawKey.trim();
        return trimmed.length() <= 255 ? trimmed : trimmed.substring(0, 255);
    }
}
