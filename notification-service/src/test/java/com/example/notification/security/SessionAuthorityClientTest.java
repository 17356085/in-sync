package com.example.notification.security;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionAuthorityClientTest {
    private static final Instant EXPIRY = Instant.ofEpochSecond(4_102_444_800L);
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void configuredAuthorityForwardsBearerAndRequiresMatchingSession() {
        AtomicReference<String> authorization = new AtomicReference<>();
        server.createContext("/api/v1/auth/session", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 200, "{\"userId\":7,\"expiresAt\":4102444800}");
        });
        server.start();

        SessionAuthorityClient client = client();
        assertThat(client.validate("opaque-token", 7, EXPIRY)).isTrue();
        assertThat(authorization).hasValue("Bearer opaque-token");
    }

    @Test
    void configuredAuthorityRejectsIdentityMismatchRedirectAndFailure() {
        AtomicReference<Integer> redirectedHits = new AtomicReference<>(0);
        AtomicReference<Boolean> redirect = new AtomicReference<>(false);
        server.createContext("/target", exchange -> {
            redirectedHits.updateAndGet(value -> value + 1);
            respond(exchange, 200, "{\"userId\":7,\"expiresAt\":4102444800}");
        });
        server.createContext("/api/v1/auth/session", exchange -> {
            if (redirect.get()) {
                respond(exchange, 302, "", "http://127.0.0.1:" + server.getAddress().getPort() + "/target");
            } else {
                respond(exchange, 200, "{\"userId\":8,\"expiresAt\":4102444800}");
            }
        });
        server.start();

        SessionAuthorityClient client = client();
        assertThat(client.validate("opaque-token", 7, EXPIRY)).isFalse();
        redirect.set(true);
        assertThat(client.validate("opaque-token", 7, EXPIRY)).isFalse();
        assertThat(redirectedHits).hasValue(0);

        server.stop(0);
        assertThat(client.validate("opaque-token", 7, EXPIRY)).isFalse();
    }

    @Test
    void unsetAuthorityKeepsStandaloneVerifier() {
        SessionAuthorityClient client = new SessionAuthorityClient("", new ObjectMapper(), HttpClient.newHttpClient());
        assertThat(client.validate("opaque-token", 7, EXPIRY)).isTrue();
    }

    @Test
    void endpointMustBeAbsoluteHttpUrlWithoutCredentialsOrQuery() {
        assertThatThrownBy(() -> new SessionAuthorityClient("not-a-url", new ObjectMapper(), HttpClient.newHttpClient()))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SessionAuthorityClient("https://user:pass@example.test/session", new ObjectMapper(), HttpClient.newHttpClient()))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SessionAuthorityClient("https://example.test/session?token=bad", new ObjectMapper(), HttpClient.newHttpClient()))
                .isInstanceOf(IllegalStateException.class);
    }

    private SessionAuthorityClient client() {
        return new SessionAuthorityClient(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1/auth/session",
                new ObjectMapper(),
                HttpClient.newHttpClient()
        );
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        respond(exchange, status, body, null);
    }

    private static void respond(HttpExchange exchange, int status, String body, String location) throws IOException {
        if (location != null) exchange.getResponseHeaders().set("Location", location);
        byte[] payload = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, payload.length);
        try (var output = exchange.getResponseBody()) {
            output.write(payload);
        }
    }
}
