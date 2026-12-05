package com.example.demo.threads.export;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Projects only the requesting author's stored content, including its visibility status. */
@Component
public class AccountContentExport {
    private static final int MAX_ROWS_PER_KIND = 2_000;
    private static final long MAX_BODY_BYTES = 8L * 1024 * 1024;

    private final NamedParameterJdbcTemplate jdbc;

    public AccountContentExport(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // The caller owns the read snapshot shared with the other Core export sections.
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public ContentData read(long ownerId) {
        Map<String, Number> parameters = Map.of("owner", ownerId, "probe", MAX_ROWS_PER_KIND + 1);
        Size threadSize = measure("""
                SELECT COUNT(*) AS row_count, COALESCE(SUM(body_size), 0) AS byte_count FROM (
                    SELECT OCTET_LENGTH(content_md) AS body_size FROM threads WHERE author_id = :owner
                    LIMIT :probe
                ) owned
                """, parameters);
        Size postSize = measure("""
                SELECT COUNT(*) AS row_count, COALESCE(SUM(body_size), 0) AS byte_count FROM (
                    SELECT OCTET_LENGTH(content_md) AS body_size FROM posts WHERE author_id = :owner
                    LIMIT :probe
                ) owned
                """, parameters);
        if (threadSize.rows() > MAX_ROWS_PER_KIND || postSize.rows() > MAX_ROWS_PER_KIND
                || threadSize.bytes() + postSize.bytes() > MAX_BODY_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "本人帖子或评论超出单次导出上限");
        }

        var threads = jdbc.query("""
                SELECT id, section_id, title, content_md, spoiler, status, created_at, updated_at
                FROM threads WHERE author_id = :owner ORDER BY id LIMIT :probe
                """, parameters, (rs, row) -> new ThreadEntry(rs.getLong("id"), rs.getLong("section_id"),
                rs.getString("title"), rs.getString("content_md"), rs.getBoolean("spoiler"), rs.getString("status"),
                instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("updated_at"))));
        var posts = jdbc.query("""
                SELECT id, thread_id, reply_to_post_id, content_md, status, created_at, updated_at
                FROM posts WHERE author_id = :owner ORDER BY id LIMIT :probe
                """, parameters, (rs, row) -> new PostEntry(rs.getLong("id"), rs.getLong("thread_id"),
                rs.getObject("reply_to_post_id", Long.class), rs.getString("content_md"), rs.getString("status"),
                instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("updated_at"))));
        return new ContentData(List.copyOf(threads), List.copyOf(posts));
    }

    private Size measure(String sql, Map<String, Number> parameters) {
        return jdbc.queryForObject(sql, parameters, (rs, row) -> new Size(
                rs.getLong("row_count"), rs.getLong("byte_count")));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private record Size(long rows, long bytes) {}

    public record ContentData(List<ThreadEntry> threads, List<PostEntry> posts) {}

    public record ThreadEntry(long id, long sectionId, String title, String markdown, boolean spoiler, String status,
            Instant createdAt, Instant updatedAt) {}

    public record PostEntry(long id, long threadId, Long inReplyTo, String markdown, String status,
            Instant createdAt, Instant updatedAt) {}
}
