package com.example.demo.user.service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Leases jobs briefly; owner-service HTTP calls are made outside the lease transaction. */
@Component
public class AccountClosureQueue {
    private static final Duration LEASE = Duration.ofSeconds(30);
    private final JdbcTemplate jdbc;

    public AccountClosureQueue(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<Job> claim(Instant now) {
        Timestamp eligible = Timestamp.from(now);
        var jobs = jdbc.query("""
                SELECT user_id, chat_completed_at, notification_completed_at, attempt_count
                FROM account_closure_jobs
                WHERE completed_at IS NULL AND next_attempt_at <= ?
                  AND (leased_until IS NULL OR leased_until <= ?)
                ORDER BY next_attempt_at, user_id
                LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (rs, row) -> new Job(rs.getLong("user_id"), UUID.randomUUID().toString(),
                rs.getTimestamp("chat_completed_at") != null, rs.getTimestamp("notification_completed_at") != null,
                rs.getInt("attempt_count")), eligible, eligible);
        if (jobs.isEmpty()) {
            return Optional.empty();
        }
        Job job = jobs.getFirst();
        jdbc.update("UPDATE account_closure_jobs SET lease_id = ?, leased_until = ? WHERE user_id = ?",
                job.leaseId(), Timestamp.from(now.plus(LEASE)), job.userId());
        return Optional.of(job);
    }

    public boolean acknowledge(Job job, ServiceOwner owner, Instant now) {
        String completionColumn = owner == ServiceOwner.CHAT ? "chat_completed_at" : "notification_completed_at";
        return jdbc.update("UPDATE account_closure_jobs SET " + completionColumn
                        + " = COALESCE(" + completionColumn + ", ?) WHERE user_id = ? AND lease_id = ?",
                Timestamp.from(now), job.userId(), job.leaseId()) == 1;
    }

    public void release(Job job, Instant now) {
        long delaySeconds = Math.min(600L, 15L << Math.min(job.previousAttempts(), 6));
        jdbc.update("""
                UPDATE account_closure_jobs
                SET completed_at = CASE WHEN chat_completed_at IS NOT NULL AND notification_completed_at IS NOT NULL
                    THEN ? ELSE NULL END,
                    attempt_count = ?, next_attempt_at = ?, lease_id = NULL, leased_until = NULL
                WHERE user_id = ? AND lease_id = ?
                """, Timestamp.from(now), Math.min(job.previousAttempts() + 1, 30),
                Timestamp.from(now.plusSeconds(delaySeconds)), job.userId(), job.leaseId());
    }

    public enum ServiceOwner { CHAT, NOTIFICATION }

    public record Job(long userId, String leaseId, boolean chatCompleted, boolean notificationCompleted,
            int previousAttempts) {}
}
