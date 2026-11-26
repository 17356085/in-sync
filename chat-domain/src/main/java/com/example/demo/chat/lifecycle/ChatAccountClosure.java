package com.example.demo.chat.lifecycle;

import java.util.List;

import com.example.demo.chat.service.ChatDirectory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Applies the chat-owned cleanup for an account that Core has closed. */
@Service
@ConditionalOnProperty(name = "app.chat.owner", havingValue = "local", matchIfMissing = true)
public class ChatAccountClosure {
    private final JdbcTemplate jdbc;
    private final ChatDirectory directory;

    public ChatAccountClosure(JdbcTemplate jdbc, ChatDirectory directory) {
        this.jdbc = jdbc;
        this.directory = directory;
    }

    /**
     * Retains conversations and messages while removing the closed account's
     * private state and making its memberships unusable. Account locking occurs
     * before conversation row locks, matching normal chat writes.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void close(long ownerId) {
        if (ownerId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号编号无效");
        }
        directory.lockAccountForClosure(ownerId);
        List<Long> ownedGroups = jdbc.query("""
                SELECT id
                FROM chat_conversations
                WHERE owner_id = ? AND direct_low_id IS NULL AND state <> 'CLOSED'
                ORDER BY id
                FOR UPDATE
                """, (rs, row) -> rs.getLong("id"), ownerId);
        for (long conversationId : ownedGroups) {
            Long replacement = jdbc.query("""
                    SELECT user_id
                    FROM chat_members
                    WHERE conversation_id = ? AND state = 'JOINED' AND user_id <> ?
                    ORDER BY user_id
                    LIMIT 1
                    """, (rs, row) -> rs.getLong("user_id"), conversationId, ownerId)
                    .stream().findFirst().orElse(null);
            if (replacement == null) {
                jdbc.update("""
                        UPDATE chat_conversations
                        SET state = 'CLOSED', updated_at = CURRENT_TIMESTAMP(6)
                        WHERE id = ? AND state <> 'CLOSED'
                        """, conversationId);
                jdbc.update("UPDATE chat_members SET mute_until = NULL WHERE conversation_id = ?", conversationId);
            } else {
                jdbc.update("""
                        UPDATE chat_conversations
                        SET owner_id = ?, updated_at = CURRENT_TIMESTAMP(6)
                        WHERE id = ? AND owner_id = ? AND state <> 'CLOSED'
                        """, replacement, conversationId, ownerId);
            }
        }
        jdbc.update("""
                UPDATE chat_members
                SET state = 'LEFT', invited_at = NULL, visible_from_seq = 0, last_read_seq = 0, mute_until = NULL
                WHERE user_id = ?
                """, ownerId);
        jdbc.update("DELETE FROM chat_preferences WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM chat_daily_usage WHERE user_id = ?", ownerId);
    }
}
