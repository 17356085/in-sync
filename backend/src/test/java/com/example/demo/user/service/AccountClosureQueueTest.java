package com.example.demo.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.user.service.AccountClosureQueue.ServiceOwner;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class AccountClosureQueueTest {
    private static final Instant NOW = Instant.parse("2026-11-26T00:00:00Z");
    private AccountClosureQueue queue;

    @BeforeEach
    void seed() {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:closure-queue-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("""
                CREATE TABLE account_closure_jobs (
                    user_id BIGINT PRIMARY KEY,
                    chat_completed_at TIMESTAMP NULL,
                    notification_completed_at TIMESTAMP NULL,
                    next_attempt_at TIMESTAMP NOT NULL,
                    completed_at TIMESTAMP NULL,
                    attempt_count INT NOT NULL DEFAULT 0,
                    lease_id VARCHAR(36),
                    leased_until TIMESTAMP NULL
                )
                """);
        jdbc.update("INSERT INTO account_closure_jobs (user_id, next_attempt_at) VALUES (?, ?)",
                10L, Timestamp.from(NOW));
        queue = new AccountClosureQueue(jdbc);
    }

    @Test
    void resumes_an_incomplete_job_without_repeating_the_owner_acknowledged_already() {
        var first = queue.claim(NOW).orElseThrow();
        assertThat(queue.claim(NOW)).isEmpty();
        assertThat(queue.acknowledge(first, ServiceOwner.CHAT, NOW)).isTrue();
        queue.release(first, NOW);
        assertThat(queue.claim(NOW.plusSeconds(14))).isEmpty();

        Instant retry = NOW.plusSeconds(15);
        var second = queue.claim(retry).orElseThrow();
        assertThat(second.chatCompleted()).isTrue();
        assertThat(second.notificationCompleted()).isFalse();
        assertThat(queue.acknowledge(second, ServiceOwner.NOTIFICATION, retry)).isTrue();
        queue.release(second, retry);
        assertThat(queue.claim(NOW.plusSeconds(3_600))).isEmpty();
    }

    @Test
    void an_expired_lease_cannot_acknowledge_a_job_claimed_by_another_worker() {
        var first = queue.claim(NOW).orElseThrow();
        var replacement = queue.claim(NOW.plusSeconds(31)).orElseThrow();
        assertThat(replacement.userId()).isEqualTo(first.userId());
        assertThat(replacement.leaseId()).isNotEqualTo(first.leaseId());
        assertThat(queue.acknowledge(first, ServiceOwner.CHAT, NOW.plusSeconds(32))).isFalse();
        assertThat(queue.acknowledge(replacement, ServiceOwner.CHAT, NOW.plusSeconds(32))).isTrue();
    }
}
