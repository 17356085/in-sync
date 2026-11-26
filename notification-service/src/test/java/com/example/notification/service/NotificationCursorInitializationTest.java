package com.example.notification.service;

import com.example.notification.dto.CreateNotificationRequest;
import com.example.notification.dto.NotificationDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.aot.DisabledInAotMode;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real-database evidence for first-owner stream-cursor initialization and serialization. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@ActiveProfiles("test")
@DisabledInAotMode
class NotificationCursorInitializationTest {
    private static final Long OWNER = 10801L;
    private static final Long ROLLBACK_OWNER = 10802L;
    private static final String DATABASE = "notification_cursor_" + UUID.randomUUID();

    @Autowired PersistentNotificationService notifications;
    @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean NotificationEventLog events;
    @MockitoSpyBean JdbcTemplate jdbc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry properties) {
        String mysqlUrl = System.getenv("NOTIFICATION_CURSOR_MYSQL_URL");
        if (mysqlUrl == null || mysqlUrl.isBlank()) {
            properties.add("spring.datasource.url", () ->
                    "jdbc:h2:mem:" + DATABASE + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE");
            properties.add("spring.datasource.username", () -> "sa");
            properties.add("spring.datasource.password", () -> "");
            properties.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            return;
        }
        if (!mysqlUrl.matches("jdbc:mysql://127[.]0[.]0[.]1:33183/notification_stream_acceptance_[a-z0-9_]+(?:[?].*)?")) {
            throw new IllegalArgumentException(
                    "Expected a dedicated loopback notification_stream_acceptance_ MySQL schema on port 33183");
        }
        String username = System.getenv("NOTIFICATION_CURSOR_MYSQL_USER");
        String password = System.getenv("NOTIFICATION_CURSOR_MYSQL_PASSWORD");
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalArgumentException("Dedicated MySQL test credentials are required");
        }
        properties.add("spring.datasource.url", () -> mysqlUrl);
        properties.add("spring.datasource.username", () -> username);
        properties.add("spring.datasource.password", () -> password);
        properties.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        properties.add("spring.datasource.hikari.transaction-isolation", () -> "TRANSACTION_REPEATABLE_READ");
    }

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM notification_stream_event");
        jdbc.update("DELETE FROM notification_stream_cursor");
        jdbc.update("DELETE FROM notifications");
    }

    @Test
    void distinctFirstOwnerEventsInitializeOneDurableCursorWithoutGaps() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(3);
        CountDownLatch ready = new CountDownLatch(3);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<NotificationDto>> futures = new ArrayList<>();
        try {
            for (Role role : Role.values()) {
                futures.add(submitCreate(pool, role, ready, start));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<NotificationDto> returned = new ArrayList<>();
            for (Future<NotificationDto> future : futures) {
                returned.add(future.get(10, TimeUnit.SECONDS));
            }

            long notificationCount = queryLong("SELECT COUNT(*) FROM notifications WHERE user_id=?", OWNER);
            long cursor = queryLong("SELECT next_sequence FROM notification_stream_cursor WHERE user_id=?", OWNER);
            List<StreamRow> streamRows = jdbc.query(
                    "SELECT user_id,sequence_id,notification_id,event_kind "
                            + "FROM notification_stream_event ORDER BY user_id,sequence_id",
                    (rs, rowNum) -> new StreamRow(rs.getLong("user_id"), rs.getLong("sequence_id"),
                            rs.getLong("notification_id"), rs.getString("event_kind"))
            );

            assertThat(returned).hasSize(3).doesNotContainNull();
            assertThat(returned).extracting(NotificationDto::getId).doesNotHaveDuplicates();
            assertThat(notificationCount).isEqualTo(3L);
            assertThat(cursor).isEqualTo(3L);
            assertThat(streamRows).hasSize(3);
            assertThat(streamRows).extracting(StreamRow::owner).containsOnly(OWNER);
            assertThat(streamRows).extracting(StreamRow::sequence).containsExactly(1L, 2L, 3L);
            assertThat(streamRows).extracting(StreamRow::kind).containsExactly("created", "created", "created");
        } finally {
            start.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS))
                    .as("executor must terminate during cleanup")
                    .isTrue();
        }
    }

    @Test
    void failedFirstAllocationRollsBackCursorBeforeLaterValidCreate() {
        long missingNotificationId = Long.MAX_VALUE;
        assertThatThrownBy(() -> new TransactionTemplate(transactions).execute(status -> {
            events.append(ROLLBACK_OWNER, missingNotificationId, "created");
            return null;
        })).isInstanceOf(DataAccessException.class);

        assertThat(queryLong(
                "SELECT COUNT(*) FROM notification_stream_cursor WHERE user_id=?", ROLLBACK_OWNER
        )).isZero();
        assertThat(events.current(ROLLBACK_OWNER)).isZero();
        assertThat(queryLong(
                "SELECT COUNT(*) FROM notification_stream_event WHERE user_id=?", ROLLBACK_OWNER
        )).isZero();

        NotificationDto created = notifications.create(request(Role.A, ROLLBACK_OWNER));
        assertThat(created).isNotNull();
        assertThat(events.current(ROLLBACK_OWNER)).isEqualTo(1L);
        assertThat(events.after(ROLLBACK_OWNER, 0, 100))
                .extracting(NotificationEventLog.Event::cursor, NotificationEventLog.Event::kind)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("1", "created"));
        assertThat(queryLong(
                "SELECT COUNT(*) FROM notifications WHERE user_id=?", ROLLBACK_OWNER
        )).isEqualTo(1L);
    }

    private Future<NotificationDto> submitCreate(
            ExecutorService pool,
            Role currentRole,
            CountDownLatch ready,
            CountDownLatch start
    ) {
        return pool.submit(() -> {
            ready.countDown();
            assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
            return notifications.create(request(currentRole));
        });
    }

    private CreateNotificationRequest request(Role role) {
        return request(role, OWNER);
    }

    private CreateNotificationRequest request(Role role, Long owner) {
        CreateNotificationRequest request = new CreateNotificationRequest();
        request.setEventId(UUID.randomUUID());
        request.setUserId(owner);
        request.setType("system");
        request.setTitle("cursor-init-" + role.name().toLowerCase(Locale.ROOT));
        request.setContent("cursor initialization evidence");
        return request;
    }

    private long queryLong(String sql, Object argument) {
        Long value = jdbc.queryForObject(sql, Long.class, argument);
        return value == null ? 0L : value;
    }

    private record StreamRow(long owner, long sequence, long notificationId, String kind) {}

    private enum Role {
        A,
        B,
        C
    }
}
