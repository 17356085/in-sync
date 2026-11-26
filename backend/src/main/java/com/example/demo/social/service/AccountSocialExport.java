package com.example.demo.social.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Reads relationship references and decisions visible to the account owner. */
@Component
public class AccountSocialExport {
    private static final int MAX_ROWS = 2_000;
    private final NamedParameterJdbcTemplate jdbc;

    public AccountSocialExport(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public SocialData read(long ownerId) {
        Map<String, Number> parameters = Map.of("owner", ownerId, "probe", MAX_ROWS + 1);
        var following = jdbc.query("""
                SELECT following_id, created_at FROM user_follows
                WHERE follower_id = :owner ORDER BY id LIMIT :probe
                """, parameters, (rs, row) -> new Follow(rs.getLong("following_id"),
                instant(rs.getTimestamp("created_at"))));
        var followers = jdbc.query("""
                SELECT follower_id, created_at FROM user_follows
                WHERE following_id = :owner ORDER BY id LIMIT :probe
                """, parameters, (rs, row) -> new Follow(rs.getLong("follower_id"),
                instant(rs.getTimestamp("created_at"))));
        var requests = jdbc.query("""
                SELECT CASE WHEN low_id = :owner THEN high_id ELSE low_id END AS peer_id,
                       requester_id, state, created_at, decided_at
                FROM social_friend_requests WHERE low_id = :owner OR high_id = :owner
                ORDER BY low_id, high_id LIMIT :probe
                """, parameters, (rs, row) -> new FriendRequest(rs.getLong("peer_id"),
                rs.getLong("requester_id") == ownerId, rs.getString("state"),
                instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("decided_at"))));
        var blocks = jdbc.query("""
                SELECT blocked_id FROM chat_blocks WHERE blocker_id = :owner ORDER BY blocked_id LIMIT :probe
                """, parameters, (rs, row) -> rs.getLong("blocked_id"));
        if (following.size() > MAX_ROWS || followers.size() > MAX_ROWS
                || requests.size() > MAX_ROWS || blocks.size() > MAX_ROWS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "社交关系记录超出单次导出上限");
        }
        return new SocialData(List.copyOf(following), List.copyOf(followers), List.copyOf(requests), List.copyOf(blocks));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    public record SocialData(List<Follow> following, List<Follow> followers, List<FriendRequest> friendRequests,
            List<Long> blockedUserIds) {}

    public record Follow(long userId, Instant createdAt) {}

    public record FriendRequest(long userId, boolean requestedByOwner, String status, Instant createdAt,
            Instant decidedAt) {}
}
