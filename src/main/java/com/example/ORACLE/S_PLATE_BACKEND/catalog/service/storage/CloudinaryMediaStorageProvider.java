package com.example.ORACLE.S_PLATE_BACKEND.catalog.service.storage;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.media.provider", havingValue = "cloudinary")
public class CloudinaryMediaStorageProvider implements MediaStorageProvider {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryMediaStorageProvider.class);

    private final String cloudName;
    private final String apiKey;
    private final String apiSecret;
    private final String folder;
    private final String apiBaseUrl;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public CloudinaryMediaStorageProvider(
            @Value("${app.media.cloudinary.cloud-name:}") String cloudName,
            @Value("${app.media.cloudinary.api-key:}") String apiKey,
            @Value("${app.media.cloudinary.api-secret:}") String apiSecret,
            @Value("${app.media.cloudinary.folder:oracles_plate}") String folder,
            @Value("${app.media.cloudinary.api-base-url:https://api.cloudinary.com/v1_1}") String apiBaseUrl,
            @Value("${app.media.timeout-seconds:20}") long timeoutSeconds,
            ObjectMapper objectMapper
    ) {
        this.cloudName = cloudName == null ? "" : cloudName.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.apiSecret = apiSecret == null ? "" : apiSecret.trim();
        this.folder = folder == null || folder.isBlank() ? "oracles_plate" : folder.trim();
        this.apiBaseUrl = apiBaseUrl.endsWith("/") ? apiBaseUrl.substring(0, apiBaseUrl.length() - 1) : apiBaseUrl;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                .build();
    }

    @PostConstruct
    public void validateConfiguration() {
        if (cloudName.isBlank() || apiKey.isBlank() || apiSecret.isBlank()) {
            throw new IllegalStateException(
                    "Cloudinary media provider selected (app.media.provider=cloudinary) but " +
                    "APP_MEDIA_CLOUDINARY_CLOUD_NAME / API_KEY / API_SECRET are not configured"
            );
        }
    }

    @Override
    public String providerName() {
        return "cloudinary";
    }

    @Override
    public StoredObject store(String objectKey, byte[] bytes, String contentType) {
        String publicId = stripExtension(objectKey);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());

        TreeMap<String, String> signedParams = new TreeMap<>();
        signedParams.put("folder", folder);
        signedParams.put("public_id", publicId);
        signedParams.put("timestamp", timestamp);
        String signature = sign(signedParams);

        String boundary = "----OracleBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody = buildMultipartBody(boundary, publicId, timestamp, signature, objectKey, bytes, contentType);

        URI uri = URI.create(apiBaseUrl + "/" + cloudName + "/image/upload");
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(25))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Cloudinary upload rejected with status {}", response.statusCode());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "MEDIA_UPLOAD_FAILED",
                        "Cloud media provider rejected image upload");
            }
            JsonNode json = objectMapper.readTree(response.body());
            String secureUrl = json.path("secure_url").asText("");
            String returnedPublicId = json.path("public_id").asText(folder + "/" + publicId);
            if (secureUrl.isBlank()) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "MEDIA_UPLOAD_FAILED",
                        "Cloud media provider did not return an image URL");
            }
            return new StoredObject(returnedPublicId, secureUrl, null);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Cloudinary upload error: {}", ex.getMessage());
            throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "MEDIA_UPLOAD_FAILED",
                    "Cloud media upload failed or timed out");
        }
    }

    @Override
    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        String normalizedId = objectKey.startsWith(folder + "/") ? objectKey : folder + "/" + stripExtension(objectKey);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());

        TreeMap<String, String> signedParams = new TreeMap<>();
        signedParams.put("public_id", normalizedId);
        signedParams.put("timestamp", timestamp);
        String signature = sign(signedParams);

        String form = "public_id=" + encode(normalizedId)
                + "&api_key=" + encode(apiKey)
                + "&timestamp=" + encode(timestamp)
                + "&signature=" + encode(signature);

        URI uri = URI.create(apiBaseUrl + "/" + cloudName + "/image/destroy");
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();

        try {
            httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Cloudinary delete failed for {}: {}", normalizedId, ex.getMessage());
        }
    }

    private String sign(TreeMap<String, String> params) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!first) sb.append('&');
            sb.append(entry.getKey()).append('=').append(entry.getValue());
            first = false;
        }
        sb.append(apiSecret);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-1 not available", ex);
        }
    }

    private byte[] buildMultipartBody(
            String boundary,
            String publicId,
            String timestamp,
            String signature,
            String fileName,
            byte[] bytes,
            String contentType
    ) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            writeField(out, boundary, "api_key", apiKey);
            writeField(out, boundary, "timestamp", timestamp);
            writeField(out, boundary, "folder", folder);
            writeField(out, boundary, "public_id", publicId);
            writeField(out, boundary, "signature", signature);

            out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(bytes);
            out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to build multipart payload", ex);
        }
    }

    private void writeField(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private String stripExtension(String key) {
        String clean = key.replace("\\", "/").replaceAll("^/+", "");
        int dot = clean.lastIndexOf('.');
        return dot > 0 ? clean.substring(0, dot) : clean;
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
