package com.example.demo.chat.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import com.example.demo.chat.service.ChatDirectory;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class ChatAccountClosureTest {
    private JdbcTemplate jdbc;
    private ChatDirectory directory;
    private ChatAccountClosure closure;

    @BeforeEach
    void setUp() {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:chat-closure-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE chat_conversations (id BIGINT PRIMARY KEY, direct_low_id BIGINT,"
                + " direct_high_id BIGINT, owner_id BIGINT, state VARCHAR(12), updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE chat_members (conversation_id BIGINT, user_id BIGINT, state VARCHAR(12),"
                + " invited_at TIMESTAMP, visible_from_seq BIGINT, last_read_seq BIGINT, mute_until BIGINT)");
        jdbc.execute("CREATE TABLE chat_messages (conversation_id BIGINT, id BIGINT, body VARCHAR(1000))");
        jdbc.execute("CREATE TABLE chat_preferences (user_id BIGINT PRIMARY KEY, allow_requests BOOLEAN)");
        jdbc.execute("CREATE TABLE chat_daily_usage (user_id BIGINT, quota_date DATE, used_count INT)");
        directory = mock(ChatDirectory.class);
        closure = new ChatAccountClosure(jdbc, directory);
    }

    @Test
    void closes_private_state_transfers_groups_and_retains_shared_history() {
        jdbc.update("INSERT INTO chat_conversations VALUES"
                + " (1, 7, 9, NULL, 'ACTIVE', CURRENT_TIMESTAMP),"
                + " (2, NULL, NULL, 7, 'ACTIVE', CURRENT_TIMESTAMP),"
                + " (3, NULL, NULL, 7, 'ACTIVE', CURRENT_TIMESTAMP),"
                + " (4, NULL, NULL, 99, 'ACTIVE', CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO chat_members VALUES"
                + " (1, 7, 'JOINED', NULL, 1, 2, 0), (1, 9, 'JOINED', NULL, 1, 1, NULL),"
                + " (2, 7, 'JOINED', NULL, 1, 2, 123), (2, 4, 'JOINED', NULL, 1, 1, NULL),"
                + " (2, 11, 'JOINED', NULL, 1, 1, NULL),"
                + " (3, 7, 'JOINED', NULL, 1, 1, 0),"
                + " (4, 99, 'JOINED', NULL, 1, 1, NULL)");
        jdbc.update("INSERT INTO chat_preferences VALUES (7, TRUE), (99, FALSE)");
        jdbc.update("INSERT INTO chat_daily_usage VALUES (7, CURRENT_DATE, 4), (99, CURRENT_DATE, 2)");
        jdbc.update("INSERT INTO chat_messages VALUES (1, 101, 'direct history'), (2, 102, 'group history'),"
                + " (3, 103, 'closed group history')");

        closure.close(7);

        assertThat(jdbc.queryForObject("SELECT owner_id FROM chat_conversations WHERE id = 2", Long.class))
                .isEqualTo(4L);
        assertThat(jdbc.queryForObject("SELECT state FROM chat_conversations WHERE id = 3", String.class))
                .isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject("SELECT state FROM chat_conversations WHERE id = 1", String.class))
                .isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT owner_id FROM chat_conversations WHERE id = 4", Long.class))
                .isEqualTo(99L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_messages", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT body FROM chat_messages WHERE id = 101", String.class))
                .isEqualTo("direct history");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_members WHERE user_id = 7 AND state = 'LEFT'",
                Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_members WHERE user_id = 7 AND mute_until IS NULL",
                Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_preferences WHERE user_id = 7", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_daily_usage WHERE user_id = 7", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_preferences WHERE user_id = 99", Integer.class))
                .isEqualTo(1);
        verify(directory).lockAccountForClosure(7L);
    }

    @Test
    void retry_is_idempotent_and_does_not_transfer_a_group_again() {
        jdbc.update("INSERT INTO chat_conversations VALUES (5, NULL, NULL, 7, 'ACTIVE', CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO chat_members VALUES"
                + " (5, 7, 'JOINED', NULL, 1, 0, NULL), (5, 8, 'JOINED', NULL, 1, 0, NULL)");
        jdbc.update("INSERT INTO chat_preferences VALUES (7, TRUE)");
        jdbc.update("INSERT INTO chat_daily_usage VALUES (7, CURRENT_DATE, 1)");

        closure.close(7);
        closure.close(7);

        assertThat(jdbc.queryForObject("SELECT owner_id FROM chat_conversations WHERE id = 5", Long.class))
                .isEqualTo(8L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_members WHERE user_id = 7 AND state = 'LEFT'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_preferences WHERE user_id = 7", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_daily_usage WHERE user_id = 7", Integer.class))
                .isZero();
    }

    @Test
    void rejects_non_positive_account_ids() {
        assertThatThrownBy(() -> closure.close(0)).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
    }
}
