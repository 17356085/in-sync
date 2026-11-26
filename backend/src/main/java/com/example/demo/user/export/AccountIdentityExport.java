package com.example.demo.user.export;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Reads the identity-owned portion of an account data export. */
@Component
public class AccountIdentityExport {
    private final NamedParameterJdbcTemplate jdbc;

    public AccountIdentityExport(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public IdentityData read(long ownerId) {
        Map<String, Long> owner = Map.of("owner", ownerId);
        var accounts = jdbc.query("""
                SELECT id, username, email, email_verified, phone, phone_verified, created_at
                FROM users WHERE id = :owner
                """, owner, (rs, row) -> new Account(rs.getLong("id"), rs.getString("username"),
                rs.getString("email"), rs.getBoolean("email_verified"), rs.getString("phone"),
                rs.getBoolean("phone_verified"), instant(rs.getTimestamp("created_at"))));
        if (accounts.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "账号不存在");
        }

        var profiles = jdbc.query("""
                SELECT nickname, avatar_url, bio, homepage_url, location
                FROM user_profiles WHERE user_id = :owner
                """, owner, (rs, row) -> new Profile(rs.getString("nickname"), rs.getString("avatar_url"),
                rs.getString("bio"), rs.getString("homepage_url"), rs.getString("location")));
        var preferenceRows = jdbc.query("""
                SELECT reply_enabled, mention_enabled, like_enabled, follow_enabled
                FROM user_notification_settings WHERE user_id = :owner
                """, owner, (rs, row) -> new NotificationPreferences(rs.getBoolean("reply_enabled"),
                rs.getBoolean("mention_enabled"), rs.getBoolean("like_enabled"), rs.getBoolean("follow_enabled")));
        var links = jdbc.query("""
                SELECT provider, linked_at FROM user_connected_accounts
                WHERE user_id = :owner ORDER BY provider LIMIT 33
                """, owner, (rs, row) -> new LinkedProvider(rs.getString("provider"),
                instant(rs.getTimestamp("linked_at"))));
        if (links.size() > 32) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "账号关联记录超出单次导出上限");
        }
        return new IdentityData(accounts.getFirst(), profiles.isEmpty() ? null : profiles.getFirst(),
                preferenceRows.isEmpty() ? NotificationPreferences.DEFAULTS : preferenceRows.getFirst(),
                List.copyOf(links));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    public record IdentityData(Account account, Profile profile, NotificationPreferences notificationPreferences,
            List<LinkedProvider> linkedProviders) {}

    public record Account(long id, String username, String email, boolean emailVerified,
            String phone, boolean phoneVerified, Instant createdAt) {}

    public record Profile(String nickname, String avatarUrl, String bio, String homepageUrl, String location) {}

    public record NotificationPreferences(boolean replies, boolean mentions, boolean likes, boolean follows) {
        private static final NotificationPreferences DEFAULTS = new NotificationPreferences(true, true, true, true);
    }

    public record LinkedProvider(String provider, Instant linkedAt) {}
}
