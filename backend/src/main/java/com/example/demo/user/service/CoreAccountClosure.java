package com.example.demo.user.service;

import com.example.demo.threads.service.ThreadCacheInvalidator;
import com.example.demo.user.repo.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/** Records permanent closure and the outstanding work for the owning services. */
@Service
public class CoreAccountClosure {
    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final ThreadCacheInvalidator contentCache;

    public CoreAccountClosure(UserRepository users, JdbcTemplate jdbc,
            ObjectProvider<StringRedisTemplate> redis, ObjectProvider<ObjectMapper> objectMapper) {
        this.users = users;
        this.jdbc = jdbc;
        this.contentCache = new ThreadCacheInvalidator(redis.getIfAvailable(), objectMapper.getIfAvailable(ObjectMapper::new));
    }

    @Transactional
    public void close(long ownerId, long verifiedAuthVersion) {
        var owner = users.findByIdForAccountUpdate(ownerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号不可用"));
        if (owner.getAuthVersion() != verifiedAuthVersion) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号验证已失效，请重新登录");
        }
        // Governance also locks this account row before a grant/revoke. An administrator
        // must transfer their responsibility through that workflow before closing.
        Integer adminCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM community_admin_role WHERE user_id = ?", Integer.class, ownerId);
        if (adminCount != null && adminCount > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先移交社区管理权限");
        }

        OffsetDateTime requestedAt = OffsetDateTime.now(ZoneOffset.UTC);
        owner.close(requestedAt);

        jdbc.update("DELETE FROM user_profiles WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM user_notification_settings WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM user_connected_accounts WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM auth_sessions WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM account_phone_changes WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM account_phone_challenges WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM account_email_challenges WHERE challenge_key IN (?, ?, ?, ?, ?, ?, ?)",
                "RESET:" + ownerId, "VERIFY:" + ownerId, "REPLACE_EMAIL:" + ownerId,
                "CHANGE_EMAIL:" + ownerId, "CHANGE_PHONE:" + ownerId,
                "EXPORT:" + ownerId, "CLOSE:" + ownerId);
        jdbc.update("DELETE FROM user_follows WHERE follower_id = ? OR following_id = ?", ownerId, ownerId);
        jdbc.update("DELETE FROM social_friend_requests WHERE low_id = ? OR high_id = ?", ownerId, ownerId);
        jdbc.update("DELETE FROM chat_blocks WHERE blocker_id = ? OR blocked_id = ?", ownerId, ownerId);
        jdbc.update("DELETE FROM thread_bookmarks WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM popular_search_terms WHERE account_id = ?", ownerId);
        jdbc.update("DELETE FROM community_moderator_scope WHERE user_id = ?", ownerId);
        jdbc.update("DELETE FROM notification_outbox WHERE recipient_user_id = ?", ownerId);

        jdbc.update("INSERT INTO account_closure_jobs (user_id, requested_at) VALUES (?, ?)",
                ownerId, Timestamp.from(requestedAt.toInstant()));

        var affectedThreads = jdbc.queryForList("""
                SELECT id FROM threads WHERE author_id = ?
                UNION
                SELECT thread_id FROM posts WHERE author_id = ?
                """, Long.class, ownerId, ownerId);
        if (!affectedThreads.isEmpty()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    contentCache.evictAuthorViews(affectedThreads);
                }
            });
        }
    }
}
