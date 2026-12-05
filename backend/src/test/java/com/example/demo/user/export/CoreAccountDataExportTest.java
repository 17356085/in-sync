package com.example.demo.user.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.bookmarks.service.AccountBookmarkExport;
import com.example.demo.social.service.AccountSocialExport;
import com.example.demo.threads.export.AccountContentExport;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class CoreAccountDataExportTest {
    private JdbcTemplate setup;
    private CoreAccountDataExport export;

    @BeforeEach
    void init() {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:export-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        setup = new JdbcTemplate(source);
        setup.execute("CREATE TABLE users (id BIGINT PRIMARY KEY, username VARCHAR(64), email VARCHAR(255),"
                + " email_verified BOOLEAN, phone VARCHAR(32), phone_verified BOOLEAN, created_at TIMESTAMP,"
                + " password_hash VARCHAR(255))");
        setup.execute("CREATE TABLE user_profiles (user_id BIGINT PRIMARY KEY, nickname VARCHAR, avatar_url VARCHAR,"
                + " bio VARCHAR, homepage_url VARCHAR, location VARCHAR)");
        setup.execute("CREATE TABLE user_notification_settings (user_id BIGINT PRIMARY KEY, reply_enabled BOOLEAN,"
                + " mention_enabled BOOLEAN, like_enabled BOOLEAN, follow_enabled BOOLEAN)");
        setup.execute("CREATE TABLE user_connected_accounts (user_id BIGINT, provider VARCHAR, linked_at TIMESTAMP,"
                + " external_id VARCHAR)");
        setup.execute("CREATE TABLE threads (id BIGINT, section_id BIGINT, author_id BIGINT, title VARCHAR,"
                + " content_md VARCHAR, spoiler BOOLEAN, status VARCHAR, created_at TIMESTAMP, updated_at TIMESTAMP)");
        setup.execute("CREATE TABLE posts (id BIGINT, thread_id BIGINT, author_id BIGINT, reply_to_post_id BIGINT,"
                + " content_md VARCHAR, status VARCHAR, created_at TIMESTAMP, updated_at TIMESTAMP)");
        setup.execute("CREATE TABLE user_follows (id BIGINT, follower_id BIGINT, following_id BIGINT, created_at TIMESTAMP)");
        setup.execute("CREATE TABLE social_friend_requests (low_id BIGINT, high_id BIGINT, requester_id BIGINT,"
                + " state VARCHAR, created_at TIMESTAMP, decided_at TIMESTAMP)");
        setup.execute("CREATE TABLE chat_blocks (blocker_id BIGINT, blocked_id BIGINT)");
        setup.execute("CREATE TABLE thread_bookmarks (id BIGINT, user_id BIGINT, thread_id BIGINT, created_at TIMESTAMP)");

        setup.update("INSERT INTO users (id, username, email, email_verified, phone_verified, created_at, password_hash)"
                + " VALUES (1, 'owner', 'owner@insync.test', TRUE, FALSE, CURRENT_TIMESTAMP, 'private-hash')");
        setup.update("INSERT INTO users (id, username, email, email_verified, phone_verified, created_at, password_hash)"
                + " VALUES (2, 'peer', 'peer@insync.test', TRUE, FALSE, CURRENT_TIMESTAMP, 'peer-hash')");
        setup.update("INSERT INTO user_profiles (user_id, nickname) VALUES (1, 'My profile'), (2, 'Peer profile')");
        setup.update("INSERT INTO user_connected_accounts (user_id, provider, linked_at, external_id)"
                + " VALUES (1, 'google', CURRENT_TIMESTAMP, 'private-provider-subject')");
        setup.update("INSERT INTO threads (id, section_id, author_id, title, content_md, spoiler, status, created_at)"
                + " VALUES (101, 9, 1, 'My hidden thread', 'my original', FALSE, 'HIDDEN', CURRENT_TIMESTAMP),"
                + " (102, 9, 2, 'Peer thread', 'peer original', FALSE, 'NORMAL', CURRENT_TIMESTAMP)");
        setup.update("INSERT INTO posts (id, thread_id, author_id, content_md, status, created_at)"
                + " VALUES (201, 102, 1, 'my removed reply', 'DELETED', CURRENT_TIMESTAMP),"
                + " (202, 101, 2, 'peer reply', 'NORMAL', CURRENT_TIMESTAMP)");
        setup.update("INSERT INTO user_follows VALUES (1, 1, 2, CURRENT_TIMESTAMP)");
        setup.update("INSERT INTO chat_blocks VALUES (3, 1), (1, 4)");
        setup.update("INSERT INTO thread_bookmarks VALUES (11, 1, 102, CURRENT_TIMESTAMP),"
                + " (12, 2, 101, CURRENT_TIMESTAMP)");

        var jdbc = new NamedParameterJdbcTemplate(source);
        export = new CoreAccountDataExport(new AccountIdentityExport(jdbc), new AccountContentExport(jdbc),
                new AccountSocialExport(jdbc), new AccountBookmarkExport(jdbc));
    }

    @Test
    void includes_owner_content_at_all_statuses_and_omits_peer_data_and_credentials() {
        var result = export.read(1);

        assertThat(result.identity().account().email()).isEqualTo("owner@insync.test");
        assertThat(result.identity().profile().nickname()).isEqualTo("My profile");
        assertThat(result.identity().notificationPreferences().replies()).isTrue();
        assertThat(result.identity().linkedProviders()).extracting(AccountIdentityExport.LinkedProvider::provider)
                .containsExactly("google");
        assertThat(result.content().threads()).extracting(AccountContentExport.ThreadEntry::status)
                .containsExactly("HIDDEN");
        assertThat(result.content().posts()).extracting(AccountContentExport.PostEntry::markdown)
                .containsExactly("my removed reply");
        assertThat(result.social().following()).extracting(AccountSocialExport.Follow::userId).containsExactly(2L);
        assertThat(result.social().blockedUserIds()).containsExactly(4L);
        assertThat(result.bookmarks()).extracting(AccountBookmarkExport.Bookmark::threadId).containsExactly(102L);
        assertThat(result.toString()).doesNotContain("private-hash", "private-provider-subject", "peer@insync.test",
                "peer original", "peer reply");
    }

    @Test
    void rejects_an_export_over_the_content_limit_and_unknown_owners() {
        setup.update("INSERT INTO posts (id, thread_id, author_id, content_md, status)"
                + " SELECT X + 500, 101, 1, 'owned', 'NORMAL' FROM SYSTEM_RANGE(1, 2000)");

        assertThatThrownBy(() -> export.read(1)).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode().value()).isEqualTo(409));
        assertThatThrownBy(() -> export.read(3)).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode().value()).isEqualTo(404));
    }
}
