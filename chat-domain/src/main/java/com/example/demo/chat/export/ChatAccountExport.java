package com.example.demo.chat.export;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Reads the chat-owned portion of the requesting account's data export. */
@Service
@ConditionalOnProperty(name = "app.chat.owner", havingValue = "local", matchIfMissing = true)
public class ChatAccountExport {
    private static final int MAX_ROWS = 2_000;
    private static final int PROBE_ROWS = MAX_ROWS + 1;

    private final JdbcTemplate jdbc;
    private final boolean requestDefault;

    public ChatAccountExport(JdbcTemplate jdbc,
            @Value("${app.chat.allow-requests-default:false}") boolean requestDefault) {
        this.jdbc = jdbc;
        this.requestDefault = requestDefault;
    }

    /**
     * Reads only records the owner can currently access. The caller's transaction
     * provides one repeatable snapshot for the preference, memberships and messages.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 15)
    public Snapshot read(long ownerId) {
        if (ownerId <= 0) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        boolean allowRequests = jdbc.query("""
                SELECT allow_requests FROM chat_preferences WHERE user_id = ?
                """, (rs, row) -> rs.getBoolean(1), ownerId).stream().findFirst().orElse(requestDefault);
        List<Membership> memberships = jdbc.query("""
                SELECT conversation_id, state, invited_at, visible_from_seq, last_read_seq, mute_until
                FROM chat_members
                WHERE user_id = ?
                ORDER BY conversation_id
                LIMIT ?
                """, (rs, row) -> new Membership(rs.getLong("conversation_id"), rs.getString("state"),
                instant(rs.getTimestamp("invited_at")), rs.getLong("visible_from_seq"),
                rs.getLong("last_read_seq"), nullableLong(rs, "mute_until")), ownerId, PROBE_ROWS);
        List<SentMessage> sentMessages = jdbc.query("""
                SELECT msg.conversation_id, msg.id, msg.seq,
                       CASE WHEN msg.hidden OR msg.recalled_at IS NOT NULL THEN NULL ELSE msg.body END AS body,
                       msg.created_at,
                       (msg.hidden OR msg.recalled_at IS NOT NULL) AS redacted
                FROM chat_messages msg
                JOIN chat_conversations room ON room.id = msg.conversation_id AND room.state <> 'CLOSED'
                JOIN chat_members member ON member.conversation_id = msg.conversation_id
                    AND member.user_id = ? AND member.state = 'JOINED'
                    AND msg.seq >= member.visible_from_seq
                WHERE msg.sender_id = ?
                ORDER BY msg.conversation_id, msg.seq, msg.id
                LIMIT ?
                """, (rs, row) -> new SentMessage(rs.getLong("conversation_id"), rs.getLong("id"),
                rs.getLong("seq"), rs.getString("body"), instant(rs.getTimestamp("created_at")),
                rs.getBoolean("redacted")), ownerId, ownerId, PROBE_ROWS);
        rejectOverflow(memberships.size() > MAX_ROWS || sentMessages.size() > MAX_ROWS);
        return new Snapshot(allowRequests, List.copyOf(memberships), List.copyOf(sentMessages));
    }

    private static void rejectOverflow(boolean overflow) {
        if (overflow) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "聊天成员或自发消息超出单次导出上限");
        }
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private static Long nullableLong(java.sql.ResultSet result, String column) throws java.sql.SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    public record Snapshot(boolean allowRequests, List<Membership> memberships,
            List<SentMessage> sentMessages) {}

    /** Membership state and cursors owned by the account; no peer identity is included. */
    public record Membership(long conversationId, String state, Instant invitedAt,
            long visibleFromSeq, long lastReadSeq, Long muteUntil) {}

    /** A message authored by the account while its membership was joined. */
    public record SentMessage(long conversationId, long id, long seq, String content,
            Instant createdAt, boolean redacted) {}
}
