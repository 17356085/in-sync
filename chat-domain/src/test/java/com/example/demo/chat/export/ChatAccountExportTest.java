package com.example.demo.chat.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class ChatAccountExportTest {
    private JdbcTemplate jdbc;
    private ChatAccountExport export;

    @BeforeEach
    void setUp() {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:chat-export-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE chat_preferences (user_id BIGINT PRIMARY KEY, allow_requests BOOLEAN NOT NULL)");
        jdbc.execute("CREATE TABLE chat_conversations (id BIGINT, state VARCHAR(12))");
        jdbc.execute("CREATE TABLE chat_members (conversation_id BIGINT, user_id BIGINT, state VARCHAR(12),"
                + " invited_at TIMESTAMP, visible_from_seq BIGINT, last_read_seq BIGINT, mute_until BIGINT)");
        jdbc.execute("CREATE TABLE chat_messages (conversation_id BIGINT, id BIGINT, seq BIGINT, sender_id BIGINT,"
                + " client_message_id VARCHAR(36), body VARCHAR(1000), hidden BOOLEAN, created_at TIMESTAMP,"
                + " recalled_at TIMESTAMP)");
        export = new ChatAccountExport(jdbc, false);
    }

    @Test
    void includes_only_currently_visible_self_messages_and_redacts_bodies() {
        jdbc.update("INSERT INTO chat_preferences VALUES (1, TRUE), (2, FALSE)");
        jdbc.update("INSERT INTO chat_conversations VALUES (10, 'ACTIVE'), (11, 'ACTIVE'), (12, 'PENDING'),"
                + " (13, 'CLOSED')");
        jdbc.update("INSERT INTO chat_members VALUES"
                + " (10, 1, 'JOINED', NULL, 2, 4, 0),"
                + " (10, 2, 'JOINED', NULL, 1, 5, NULL),"
                + " (11, 1, 'LEFT', NULL, 1, 1, NULL),"
                + " (12, 1, 'INVITED', CURRENT_TIMESTAMP, 1, 0, NULL),"
                + " (13, 1, 'JOINED', NULL, 1, 0, NULL)");
        jdbc.update("INSERT INTO chat_messages VALUES"
                + " (10, 1, 1, 1, 'owner-old', 'before visibility', FALSE, CURRENT_TIMESTAMP, NULL),"
                + " (10, 2, 2, 1, 'owner-visible', 'keep this', FALSE, CURRENT_TIMESTAMP, NULL),"
                + " (10, 3, 3, 1, 'owner-hidden', 'hide this', TRUE, CURRENT_TIMESTAMP, NULL),"
                + " (10, 4, 4, 1, 'owner-recalled', 'recall this', FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),"
                + " (10, 5, 5, 2, 'peer-message', 'peer secret', FALSE, CURRENT_TIMESTAMP, NULL),"
                + " (11, 6, 1, 1, 'left-member', 'not accessible', FALSE, CURRENT_TIMESTAMP, NULL),"
                + " (12, 7, 1, 1, 'invited-member', 'not accessible', FALSE, CURRENT_TIMESTAMP, NULL),"
                + " (13, 8, 1, 1, 'closed-room', 'not accessible', FALSE, CURRENT_TIMESTAMP, NULL)");

        ChatAccountExport.Snapshot snapshot = export.read(1);

        assertThat(snapshot.allowRequests()).isTrue();
        assertThat(snapshot.memberships()).extracting(ChatAccountExport.Membership::conversationId)
                .containsExactly(10L, 11L, 12L, 13L);
        assertThat(snapshot.memberships()).extracting(ChatAccountExport.Membership::state)
                .containsExactly("JOINED", "LEFT", "INVITED", "JOINED");
        assertThat(snapshot.memberships()).extracting(ChatAccountExport.Membership::muteUntil)
                .containsExactly(0L, null, null, null);
        assertThat(snapshot.sentMessages()).extracting(ChatAccountExport.SentMessage::seq)
                .containsExactly(2L, 3L, 4L);
        assertThat(snapshot.sentMessages()).extracting(ChatAccountExport.SentMessage::content)
                .containsExactly("keep this", null, null);
        assertThat(snapshot.sentMessages()).extracting(ChatAccountExport.SentMessage::redacted)
                .containsExactly(false, true, true);
        assertThat(snapshot.toString()).doesNotContain("peer secret", "peer-message", "owner-old", "left-member",
                "invited-member");
    }

    @Test
    void isolates_each_owner_and_uses_configured_preference_default() {
        jdbc.update("INSERT INTO chat_conversations VALUES (20, 'ACTIVE')");
        jdbc.update("INSERT INTO chat_members VALUES"
                + " (20, 1, 'JOINED', NULL, 1, 0, NULL), (20, 2, 'JOINED', NULL, 1, 0, NULL)");
        jdbc.update("INSERT INTO chat_messages VALUES"
                + " (20, 1, 1, 1, 'owner-one', 'one', FALSE, CURRENT_TIMESTAMP, NULL),"
                + " (20, 2, 2, 2, 'owner-two', 'two', FALSE, CURRENT_TIMESTAMP, NULL)");

        ChatAccountExport.Snapshot ownerOne = export.read(1);
        ChatAccountExport.Snapshot ownerTwo = export.read(2);

        assertThat(ownerOne.allowRequests()).isFalse();
        assertThat(ownerOne.sentMessages()).extracting(ChatAccountExport.SentMessage::content).containsExactly("one");
        assertThat(ownerTwo.sentMessages()).extracting(ChatAccountExport.SentMessage::content).containsExactly("two");
        assertThat(ownerOne.toString()).doesNotContain("two", "owner-two");
        assertThat(ownerTwo.toString()).doesNotContain("one", "owner-one");
    }

    @Test
    void rejects_membership_or_message_overflow_with_conflict() {
        jdbc.update("INSERT INTO chat_conversations VALUES (30, 'ACTIVE')");
        jdbc.update("INSERT INTO chat_members VALUES (30, 1, 'JOINED', NULL, 1, 0, NULL)");
        jdbc.update("INSERT INTO chat_messages (conversation_id, id, seq, sender_id, client_message_id, body, hidden,"
                + " created_at, recalled_at) SELECT 30, X, X, 1, '', 'owned', FALSE, CURRENT_TIMESTAMP, NULL"
                + " FROM SYSTEM_RANGE(1, 2001)");

        assertThatThrownBy(() -> export.read(1)).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode().value()).isEqualTo(409));
    }
}
