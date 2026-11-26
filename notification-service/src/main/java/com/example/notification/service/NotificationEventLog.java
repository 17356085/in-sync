package com.example.notification.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/** Per-owner allocation serializes sequence and commit order, unlike AUTO_INCREMENT ids. */
@Service
public class NotificationEventLog {
    private final JdbcTemplate jdbc;
    private final NotificationStreamCursorDialect cursorDialect;

    @Autowired
    public NotificationEventLog(JdbcTemplate jdbc, NotificationStreamCursorDialect cursorDialect) {
        this.jdbc = jdbc;
        this.cursorDialect = cursorDialect;
    }

    public NotificationEventLog(JdbcTemplate jdbc) {
        this(jdbc, new MySqlNotificationStreamCursorDialect());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(Long userId, Long notificationId, String kind) {
        CursorState cursor = lockCursor(userId);
        if (cursor.accountClosed()) {
            throw new ResponseStatusException(HttpStatus.GONE, "账号已关闭");
        }
        long sequence = Math.addExact(cursor.nextSequence(), 1);
        jdbc.update("UPDATE notification_stream_cursor SET next_sequence=? WHERE user_id=?", sequence, userId);
        jdbc.update("INSERT INTO notification_stream_event(user_id,sequence_id,notification_id,event_kind,occurred_at) VALUES (?,?,?,?,?)",
                userId, sequence, notificationId, kind, Timestamp.from(Instant.now()));
    }

    /** Ensures and locks the owner's cursor before any owner notification row is read or written. */
    @Transactional(propagation = Propagation.MANDATORY)
    public CursorState lockCursor(Long userId) {
        cursorDialect.ensureCursor(jdbc, userId);
        return jdbc.queryForObject(
                "SELECT next_sequence, account_closed FROM notification_stream_cursor WHERE user_id=? FOR UPDATE",
                (rs, rowNum) -> new CursorState(rs.getLong("next_sequence"), rs.getBoolean("account_closed")),
                userId
        );
    }

    /** Keeps a closed-owner tombstone while removing its inbox and stream history atomically. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void closeAccount(Long userId) {
        lockCursor(userId);
        jdbc.update("UPDATE notification_stream_cursor SET account_closed=TRUE WHERE user_id=?", userId);
        jdbc.update("DELETE FROM notification_stream_event WHERE user_id=?", userId);
        jdbc.update("DELETE FROM notifications WHERE user_id=?", userId);
    }

    public long current(Long userId) {
        return jdbc.query("SELECT next_sequence FROM notification_stream_cursor WHERE user_id=?",
                (rs, row) -> rs.getLong(1), userId).stream().findFirst().orElse(0L);
    }

    public List<Event> after(Long userId, long after, int limit) {
        if (after < 0 || limit < 1 || limit > 100) throw new IllegalArgumentException("Invalid notification cursor");
        return jdbc.query("""
                SELECT sequence_id,notification_id,event_kind FROM notification_stream_event
                WHERE user_id=? AND sequence_id>? ORDER BY sequence_id LIMIT ?
                """, (rs, row) -> new Event(Long.toString(rs.getLong(1)), Long.toString(rs.getLong(2)), rs.getString(3)), userId, after, limit);
    }

    public record CursorState(long nextSequence, boolean accountClosed) {}

    public record Event(String cursor, String notificationId, String kind) {}
}
