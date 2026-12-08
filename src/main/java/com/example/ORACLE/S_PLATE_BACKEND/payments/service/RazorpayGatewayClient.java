package com.example.ORACLE.S_PLATE_BACKEND.payments.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class RazorpayGatewayClient {

    public record GatewayOrderResult(String gatewayOrderId, String status) {}
    public record GatewayRefundResult(String gatewayRefundId, String status) {}

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Value("${razorpay.key-id:}")
    private String keyId;

    @Value("${razorpay.key-secret:}")
    private String keySecret;

    @Value("${razorpay.api-base-url:https://api.razorpay.com/v1}")
    private String apiBaseUrl;

    public RazorpayGatewayClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isConfigured() {
        return keyId != null && !keyId.isBlank() && keySecret != null && !keySecret.isBlank();
    }

    public GatewayOrderResult createOrder(long amountPaise, String currency, String receipt) {
        ensureConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amountPaise);
        body.put("currency", currency);
        body.put("receipt", receipt);
        body.put("payment_capture", 1);

        JsonNode json = postJson("/orders", body);
        String id = json.path("id").asText("");
        if (id.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_INVALID_RESPONSE",
                    "Razorpay order creation did not return an order ID");
        }
        return new GatewayOrderResult(id, json.path("status").asText("created"));
    }

    public GatewayRefundResult createRefund(String gatewayPaymentId, long amountPaise, String reason) {
        ensureConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amountPaise);
        if (reason != null && !reason.isBlank()) {
            body.put("notes", Map.of("reason", reason));
        }

        JsonNode json = postJson("/payments/" + gatewayPaymentId + "/refund", body);
        String id = json.path("id").asText("");
        if (id.isBlank()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_INVALID_RESPONSE",
                    "Razorpay refund did not return a refund ID");
        }
        return new GatewayRefundResult(id, json.path("status").asText("processed"));
    }

    private JsonNode postJson(String path, Map<String, Object> payload) {
        try {
            String base = apiBaseUrl.endsWith("/") ? apiBaseUrl.substring(0, apiBaseUrl.length() - 1) : apiBaseUrl;
            String auth = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(base + path))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Basic " + auth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_API_ERROR",
                        "Razorpay returned HTTP " + response.statusCode() + ": " + response.body());
            }
            return objectMapper.readTree(response.body());
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "RAZORPAY_CONNECTION_ERROR",
                    "Failed to contact Razorpay gateway: " + ex.getMessage());
        }
    }

    private void ensureConfigured() {
        if (!isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "RAZORPAY_NOT_CONFIGURED",
                    "Razorpay merchant credentials are not configured on the server");
        }
    }
}
