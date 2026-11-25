package com.example.notification.security;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Optionally asks Core whether a bearer token is still an active user session.
 * The endpoint is process configuration, never request input, and failures are
 * deliberately treated as an invalid session when it is configured.
 */
@Component
public final class SessionAuthorityClient {
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(3);
    private static final int MAX_RESPONSE_BYTES = 4096;

    private final URI endpoint;
    private final RestClient client;
    private final ObjectMapper objectMapper;

    @Autowired
    public SessionAuthorityClient(
            @Value("${app.security.user-session-validation-url:}") String configuredEndpoint,
            ObjectMapper objectMapper
    ) {
        this(configuredEndpoint, objectMapper, HttpClient.newBuilder()
                .connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
    }

    SessionAuthorityClient(String configuredEndpoint, ObjectMapper objectMapper, HttpClient httpClient) {
        this.endpoint = parseEndpoint(configuredEndpoint);
        this.objectMapper = objectMapper;
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(REQUEST_TIMEOUT);
        this.client = RestClient.builder().requestFactory(requestFactory).build();
    }

    public boolean validate(String token, long expectedUserId, java.time.Instant expectedExpiry) {
        if (endpoint == null) {
            return true;
        }
        if (!StringUtils.hasText(token) || expectedUserId <= 0 || expectedExpiry == null) {
            return false;
        }

        try {
            return client.get().uri(endpoint)
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/json")
                    .exchange((request, response) -> {
                if (response.getStatusCode().value() != 200) {
                    return false;
                }
                byte[] payload = response.getBody().readNBytes(MAX_RESPONSE_BYTES + 1);
                if (payload.length > MAX_RESPONSE_BYTES) {
                    return false;
                }
                JsonNode json = objectMapper.readTree(payload);
                long userId = requiredPositiveLong(json, "userId");
                long expiresAt = requiredPositiveLong(json, "expiresAt");
                return userId == expectedUserId && expiresAt == expectedExpiry.getEpochSecond();
            });
        } catch (Exception rejected) {
            return false;
        }
    }

    private URI parseEndpoint(String configuredEndpoint) {
        if (!StringUtils.hasText(configuredEndpoint)) {
            return null;
        }
        try {
            URI candidate = URI.create(configuredEndpoint.trim());
            if (!candidate.isAbsolute()
                    || (!"http".equalsIgnoreCase(candidate.getScheme())
                    && !"https".equalsIgnoreCase(candidate.getScheme()))
                    || !StringUtils.hasText(candidate.getHost())
                    || candidate.getUserInfo() != null
                    || candidate.getQuery() != null
                    || candidate.getFragment() != null) {
                throw new IllegalArgumentException("USER_SESSION_VALIDATION_URL must be an absolute HTTP(S) URL without credentials or query parameters");
            }
            return candidate;
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("USER_SESSION_VALIDATION_URL is invalid", invalid);
        }
    }

    private long requiredPositiveLong(JsonNode json, String field) {
        JsonNode value = json == null ? null : json.get(field);
        if (value == null || !value.isIntegralNumber() || value.asLong() <= 0) {
            throw new IllegalArgumentException("session authority response is missing " + field);
        }
        return value.asLong();
    }
}
