package com.example.ORACLE.S_PLATE_BACKEND.identity.service;

import com.example.ORACLE.S_PLATE_BACKEND.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GoogleTokenVerifierService {

    public record VerifiedGoogleUser(
            String subject,
            String email,
            String name,
            String pictureUrl
    ) {}

    private final ObjectMapper objectMapper;
    private final Set<String> allowedClientIds;
    private final String tokenInfoUrl;
    private final HttpClient httpClient;

    public GoogleTokenVerifierService(
            ObjectMapper objectMapper,
            @Value("${app.auth.google-client-ids:}") String allowedClientIdsRaw,
            @Value("${app.auth.google-tokeninfo-url:https://oauth2.googleapis.com/tokeninfo}") String tokenInfoUrl
    ) {
        this.objectMapper = objectMapper;
        this.allowedClientIds = Arrays.stream(allowedClientIdsRaw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toUnmodifiableSet());
        this.tokenInfoUrl = tokenInfoUrl;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public VerifiedGoogleUser verify(String idToken) {
        if (allowedClientIds.isEmpty()) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "GOOGLE_AUTH_NOT_CONFIGURED",
                    "Google Sign-In is not configured on this server"
            );
        }
        if (idToken == null || idToken.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_GOOGLE_TOKEN", "Google ID token is required");
        }

        try {
            String separator = tokenInfoUrl.contains("?") ? "&" : "?";
            URI uri = URI.create(tokenInfoUrl + separator + "id_token=" + URLEncoder.encode(idToken.trim(), StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .GET()
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/json")
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_GOOGLE_TOKEN", "Google ID token verification failed");
            }

            JsonNode json = objectMapper.readTree(response.body());
            String aud = textOrNull(json, "aud");
            if (aud == null || !allowedClientIds.contains(aud)) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "GOOGLE_CLIENT_MISMATCH", "Google ID token audience is not authorized");
            }

            String iss = textOrNull(json, "iss");
            if (iss != null && !"accounts.google.com".equals(iss) && !"https://accounts.google.com".equals(iss)) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_GOOGLE_ISSUER", "Invalid Google token issuer");
            }

            boolean emailVerified = json.path("email_verified").asBoolean(false)
                    || "true".equalsIgnoreCase(textOrNull(json, "email_verified"));
            if (!emailVerified) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "GOOGLE_EMAIL_UNVERIFIED", "Google email is not verified");
            }

            String expStr = textOrNull(json, "exp");
            if (expStr != null && !expStr.isBlank()) {
                long expEpoch = Long.parseLong(expStr);
                if (expEpoch <= Instant.now().getEpochSecond()) {
                    throw new ApiException(HttpStatus.UNAUTHORIZED, "GOOGLE_TOKEN_EXPIRED", "Google ID token has expired");
                }
            }

            String email = textOrNull(json, "email");
            if (email == null || email.isBlank()) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "GOOGLE_EMAIL_MISSING", "Google ID token does not include an email");
            }

            String sub = textOrNull(json, "sub");
            String name = textOrNull(json, "name");
            String picture = textOrNull(json, "picture");

            return new VerifiedGoogleUser(
                    sub != null ? sub : email,
                    email.trim().toLowerCase(Locale.ROOT),
                    name != null && !name.isBlank() ? name.trim() : email.substring(0, email.indexOf('@')),
                    picture
            );
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_GOOGLE_TOKEN", "Unable to verify Google ID token");
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) {
            return null;
        }
        return child.asText();
    }
}
