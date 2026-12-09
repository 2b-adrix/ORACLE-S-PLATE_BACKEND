package com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component
@ConditionalOnProperty(name = "app.media.provider", havingValue = "supabase")
public class SupabaseMediaStorageProvider implements MediaStorageProvider {

    private static final Logger log = LoggerFactory.getLogger(SupabaseMediaStorageProvider.class);

    private final String supabaseUrl;
    private final String serviceRoleKey;
    private final String bucket;
    private final HttpClient httpClient;

    public SupabaseMediaStorageProvider(
            @Value("${app.media.supabase.url:}") String supabaseUrl,
            @Value("${app.media.supabase.service-role-key:}") String serviceRoleKey,
            @Value("${app.media.supabase.bucket:menu-media}") String bucket,
            @Value("${app.media.timeout-seconds:20}") long timeoutSeconds
    ) {
        String trimmedUrl = supabaseUrl == null ? "" : supabaseUrl.trim();
        this.supabaseUrl = trimmedUrl.endsWith("/") ? trimmedUrl.substring(0, trimmedUrl.length() - 1) : trimmedUrl;
        this.serviceRoleKey = serviceRoleKey == null ? "" : serviceRoleKey.trim();
        this.bucket = bucket == null || bucket.isBlank() ? "menu-media" : bucket.trim();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                .build();
    }

    @PostConstruct
    public void validateConfiguration() {
        if (supabaseUrl.isBlank() || serviceRoleKey.isBlank()) {
            throw new IllegalStateException(
                    "Supabase media provider selected (app.media.provider=supabase) but " +
                    "APP_MEDIA_SUPABASE_URL / APP_MEDIA_SUPABASE_SERVICE_ROLE_KEY are not configured"
            );
        }
    }

    @Override
    public String providerName() {
        return "supabase";
    }

    @Override
    public StoredObject store(String objectKey, byte[] bytes, String contentType) {
        String normalizedKey = objectKey.replace("\\", "/").replaceAll("^/+", "");
        URI uploadUri = URI.create(supabaseUrl + "/storage/v1/object/" + bucket + "/" + normalizedKey);

        HttpRequest request = HttpRequest.newBuilder(uploadUri)
                .timeout(Duration.ofSeconds(25))
                .header("Authorization", "Bearer " + serviceRoleKey)
                .header("apikey", serviceRoleKey)
                .header("Content-Type", contentType)
                .header("x-upsert", "true")
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Supabase Storage upload rejected with status {}", response.statusCode());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "MEDIA_UPLOAD_FAILED",
                        "Cloud storage rejected image upload");
            }
            String publicUrl = supabaseUrl + "/storage/v1/object/public/" + bucket + "/" + normalizedKey;
            return new StoredObject(normalizedKey, publicUrl, null);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Supabase Storage upload error: {}", ex.getMessage());
            throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "MEDIA_UPLOAD_FAILED",
                    "Cloud media upload failed or timed out");
        }
    }

    @Override
    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        String normalizedKey = objectKey.replace("\\", "/").replaceAll("^/+", "");
        URI deleteUri = URI.create(supabaseUrl + "/storage/v1/object/" + bucket + "/" + normalizedKey);

        HttpRequest request = HttpRequest.newBuilder(deleteUri)
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + serviceRoleKey)
                .header("apikey", serviceRoleKey)
                .DELETE()
                .build();

        try {
            httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Supabase Storage delete failed for {}: {}", normalizedKey, ex.getMessage());
        }
    }
}
