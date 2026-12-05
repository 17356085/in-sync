package com.example.demo.bookmarks.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AccountBookmarkExport {
    private static final int MAX_ROWS = 2_000;
    private final NamedParameterJdbcTemplate jdbc;

    public AccountBookmarkExport(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Bookmark> read(long ownerId) {
        var rows = jdbc.query("""
                SELECT thread_id, created_at FROM thread_bookmarks
                WHERE user_id = :owner ORDER BY id LIMIT :probe
                """, Map.of("owner", ownerId, "probe", MAX_ROWS + 1), (rs, row) ->
                new Bookmark(rs.getLong("thread_id"), rs.getTimestamp("created_at").toInstant()));
        if (rows.size() > MAX_ROWS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "收藏记录超出单次导出上限");
        }
        return List.copyOf(rows);
    }

    public record Bookmark(long threadId, Instant createdAt) {}
}
