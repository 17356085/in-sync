package com.example.notification.service;

import com.example.notification.dto.CreateNotificationRequest;
import com.example.notification.dto.NotificationDto;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.aot.DisabledInAotMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisabledInAotMode
class NotificationAccountClosureTest {
    private static final String JWT_SECRET = "closure-test-" + UUID.randomUUID() + "-" + UUID.randomUUID();
    private static final String JWT_ISSUER = "notification-closure-test";
    private static final String INTERNAL_CREDENTIAL = "closure-service-" + UUID.randomUUID() + "-" + UUID.randomUUID();
    private static final SecretKey JWT_KEY = Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8));
    private static final String CLOSURE_PATH = "/api/v1/notifications/internal/account-closure";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PersistentNotificationService notifications;

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.secret", () -> JWT_SECRET);
        registry.add("app.security.jwt.issuer", () -> JWT_ISSUER);
        registry.add("app.security.internal-service-token", () -> INTERNAL_CREDENTIAL);
    }

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM notification_stream_event");
        jdbc.update("DELETE FROM notification_stream_cursor");
        jdbc.update("DELETE FROM notifications");
    }

    @Test
    void closure_requires_internal_authority_removes_only_owner_data_and_replays_as_no_content() throws Exception {
        long owner = 12_101L;
        long peer = 12_102L;
        NotificationDto ownerNotification = create(owner, "owner");
        NotificationDto peerNotification = create(peer, "peer");

        mockMvc.perform(post(CLOSURE_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":" + owner + "}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(CLOSURE_PATH)
                        .header("Authorization", bearerToken(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":" + owner + "}"))
                .andExpect(status().isForbidden());

        closeOverHttp(owner);
        closeOverHttp(owner);

        assertThat(jdbc.queryForObject(
                "SELECT account_closed FROM notification_stream_cursor WHERE user_id=?", Boolean.class, owner
        )).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id=?", Integer.class, owner
        )).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_stream_event WHERE user_id=?", Integer.class, owner
        )).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id=?", Integer.class, peer
        )).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_stream_event WHERE user_id=?", Integer.class, peer
        )).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE id=?", Integer.class, peerNotification.getId()
        )).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE id=?", Integer.class, ownerNotification.getId()
        )).isZero();
    }

    @Test
    void closed_owner_cannot_create_or_mark_read_but_peer_can_continue() {
        long owner = 12_103L;
        long peer = 12_104L;
        NotificationDto ownerNotification = create(owner, "before-close");
        notifications.closeAccount(owner);

        assertThatThrownBy(() -> notifications.create(request(owner, "after-close")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        failure -> assertThat(failure.getStatusCode().value()).isEqualTo(410));
        assertThat(notifications.markRead(owner, ownerNotification.getId())).isNull();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id=?", Integer.class, owner
        )).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_stream_event WHERE user_id=?", Integer.class, owner
        )).isZero();

        NotificationDto peerNotification = notifications.create(request(peer, "peer-after-close"));
        assertThat(peerNotification.getId()).isPositive();
        assertThat(jdbc.queryForObject(
                "SELECT account_closed FROM notification_stream_cursor WHERE user_id=?", Boolean.class, peer
        )).isFalse();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_stream_event WHERE user_id=?", Integer.class, peer
        )).isEqualTo(1);
    }

    @Test
    void concurrent_create_and_closure_linearize_on_owner_cursor() throws Exception {
        long owner = 12_105L;
        long peer = 12_106L;
        create(peer, "peer-before-race");
        AtomicReference<Integer> rejectedStatus = new AtomicReference<>();
        try (var workers = Executors.newFixedThreadPool(2)) {
            var create = workers.submit(() -> {
                try {
                    return notifications.create(request(owner, "race-create"));
                } catch (ResponseStatusException failure) {
                    rejectedStatus.set(failure.getStatusCode().value());
                    return null;
                }
            });
            var close = workers.submit(() -> {
                notifications.closeAccount(owner);
                return null;
            });
            close.get();
            NotificationDto created = create.get();
            assertThat(created != null || rejectedStatus.get() != null).isTrue();
            if (created == null) {
                assertThat(rejectedStatus).hasValue(410);
            }
        }

        assertThat(jdbc.queryForObject(
                "SELECT account_closed FROM notification_stream_cursor WHERE user_id=?", Boolean.class, owner
        )).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id=?", Integer.class, owner
        )).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_stream_event WHERE user_id=?", Integer.class, owner
        )).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id=?", Integer.class, peer
        )).isEqualTo(1);
    }

    private void closeOverHttp(long owner) throws Exception {
        mockMvc.perform(post(CLOSURE_PATH)
                        .header("X-Internal-Service-Token", INTERNAL_CREDENTIAL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":" + owner + "}"))
                .andExpect(status().isNoContent());
    }

    private NotificationDto create(long owner, String title) {
        return notifications.create(request(owner, title));
    }

    private CreateNotificationRequest request(long owner, String title) {
        CreateNotificationRequest request = new CreateNotificationRequest();
        request.setEventId(UUID.randomUUID());
        request.setUserId(owner);
        request.setType("system");
        request.setTitle(title);
        request.setContent("closure test");
        return request;
    }

    private String bearerToken(long owner) {
        Instant now = Instant.now();
        return "Bearer " + Jwts.builder()
                .subject(Long.toString(owner))
                .issuer(JWT_ISSUER)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(JWT_KEY)
                .compact();
    }
}
