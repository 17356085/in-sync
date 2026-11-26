package com.example.demo.posts.service;

import com.example.demo.posts.dto.PostDto;
import com.example.demo.posts.entity.Post;
import com.example.demo.threads.entity.Thread;
import com.example.demo.user.entity.User;
import com.example.demo.user.entity.UserProfile;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:post_block_visibility;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.flyway.enabled=false"
})
class PostServiceBlockVisibilityIntegrationTest {

    @Autowired
    private PostService postService;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private com.example.demo.notifications.client.NotificationClient notificationClient;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    private Long threadId;
    private Long viewerId;
    private Long blockedAuthorId;
    private Long visibleAuthorId;
    private Long privateParentId;

    @BeforeEach
    void createFixture() {
        User viewer = persistUser("block-viewer", 1);
        User blockedAuthor = persistUser("blocked-author", 2);
        User visibleAuthor = persistUser("visible-author", 3);
        viewerId = viewer.getId();
        blockedAuthorId = blockedAuthor.getId();
        visibleAuthorId = visibleAuthor.getId();
        persistProfile(blockedAuthorId, "Blocked Nickname");
        persistProfile(visibleAuthorId, "Visible Nickname");

        Thread thread = new Thread();
        thread.setSectionId(1L);
        thread.setAuthorId(viewerId);
        thread.setTitle("Block visibility thread");
        thread.setContentMd("thread content");
        thread.setStatus("NORMAL");
        thread.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        thread.setUpdatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        entityManager.persist(thread);
        entityManager.flush();
        threadId = thread.getId();

        persistPost(blockedAuthorId, "blocked-comment", null, 1);
        persistPost(visibleAuthorId, "visible-comment", null, 2);
        Post parent = persistPost(blockedAuthorId, "private-parent", null, 3);
        privateParentId = parent.getId();
        persistPost(visibleAuthorId, "visible-reply", privateParentId, 4);
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void blocked_authors_are_excluded_before_pagination_and_count_in_both_directions() {
        block(viewerId, blockedAuthorId);

        assertThat(visibleComments(2)).extracting(PostDto::getContent)
                .containsExactly("visible-comment", "visible-reply");

        unblock(viewerId, blockedAuthorId);
        block(blockedAuthorId, viewerId);

        assertThat(visibleComments(2)).extracting(PostDto::getContent)
                .containsExactly("visible-comment", "visible-reply");

        unblock(blockedAuthorId, viewerId);
        assertThat(visibleComments(4)).hasSize(4);
    }

    @Test
    void visible_reply_does_not_project_private_parent_identity_until_unblocked() {
        block(viewerId, blockedAuthorId);

        PostDto reply = findByContent(visibleComments(2), "visible-reply");
        assertThat(reply.getParentAuthorId()).isNull();
        assertThat(reply.getParentAuthorUsername()).isNull();
        assertThat(reply.getParentAuthorNickname()).isNull();

        unblock(viewerId, blockedAuthorId);
        reply = findByContent(visibleComments(4), "visible-reply");
        assertThat(reply.getParentAuthorId()).isEqualTo(blockedAuthorId);
        assertThat(reply.getParentAuthorUsername()).isEqualTo("blocked-author");
        assertThat(reply.getParentAuthorNickname()).isEqualTo("Blocked Nickname");
        assertThat(privateParentId).isNotNull();
    }

    private List<PostDto> visibleComments(long expectedTotal) {
        var page = postService.listByThread(threadId, viewerId, "time", 1, 2);
        assertThat(page.getTotalElements()).isEqualTo(expectedTotal);
        return postService.listByThread(threadId, viewerId, "time", 1, 10).getContent();
    }

    private static PostDto findByContent(List<PostDto> comments, String content) {
        return comments.stream()
                .filter(comment -> content.equals(comment.getContent()))
                .findFirst()
                .orElseThrow();
    }

    private void block(Long blockerId, Long blockedId) {
        entityManager.createNativeQuery("INSERT INTO chat_blocks (blocker_id, blocked_id) VALUES (:blocker, :blocked)")
                .setParameter("blocker", blockerId)
                .setParameter("blocked", blockedId)
                .executeUpdate();
        entityManager.flush();
        entityManager.clear();
    }

    private void unblock(Long blockerId, Long blockedId) {
        entityManager.createNativeQuery("DELETE FROM chat_blocks WHERE blocker_id = :blocker AND blocked_id = :blocked")
                .setParameter("blocker", blockerId)
                .setParameter("blocked", blockedId)
                .executeUpdate();
        entityManager.flush();
        entityManager.clear();
    }

    private Post persistPost(Long authorId, String content, Long parentId, int second) {
        Post post = new Post();
        post.setThreadId(threadId);
        post.setAuthorId(authorId);
        post.setContentMd(content);
        post.setReplyToPostId(parentId);
        post.setStatus("NORMAL");
        Instant timestamp = Instant.parse("2026-02-01T00:00:00Z").plusSeconds(second);
        post.setCreatedAt(timestamp);
        post.setUpdatedAt(timestamp);
        entityManager.persist(post);
        entityManager.flush();
        return post;
    }

    private void persistProfile(Long userId, String nickname) {
        UserProfile profile = new UserProfile();
        profile.setUserId(userId);
        profile.setNickname(nickname);
        entityManager.persist(profile);
    }

    private User persistUser(String username, int suffix) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setPhone("139" + String.format("%08d", suffix));
        user.setPasswordHash("test-only-hash");
        user.setCreatedAt(OffsetDateTime.of(2026, 1, 1, 0, 0, suffix, 0, ZoneOffset.UTC));
        entityManager.persist(user);
        entityManager.flush();
        return user;
    }
}
