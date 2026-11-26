package com.example.demo.threads.repo;

import com.example.demo.sections.entity.Section;
import com.example.demo.sections.repo.SectionRepository;
import com.example.demo.posts.entity.Post;
import com.example.demo.threads.dto.ThreadQueryView;
import com.example.demo.threads.dto.ThreadRankingView;
import com.example.demo.threads.dto.ThreadFeedView;
import com.example.demo.threads.entity.Thread;
import com.example.demo.threads.entity.ThreadLike;
import com.example.demo.user.entity.User;
import com.example.demo.social.entity.UserFollow;
import com.example.demo.social.repo.SocialRepository;
import com.example.demo.user.entity.UserProfile;
import com.example.demo.user.repo.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.aot.DisabledInAotMode;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisabledInAotMode
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:ba_repo;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.datasource.driverClassName=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class ThreadRepositoryDataJpaTest {

    @Autowired ThreadRepository threadRepository;
    @Autowired SectionRepository sectionRepository;
    @Autowired UserRepository userRepository;
    @Autowired EntityManager entityManager;
    @Autowired SocialRepository social;
    @Autowired ThreadSectionPreviewRepository previews;

    @BeforeEach
    void cleanup() {
        entityManager.createQuery("DELETE FROM UserFollow").executeUpdate();
        entityManager.createQuery("DELETE FROM ThreadLike").executeUpdate();
        entityManager.createQuery("DELETE FROM Post").executeUpdate();
        threadRepository.deleteAll();
        entityManager.createQuery("DELETE FROM UserProfile").executeUpdate();
        userRepository.deleteAll();
        sectionRepository.deleteAll();
    }

    @Test
    void followingFeed_should_include_authors_beyond_first_fifty_and_page_stably() {
        Section section = new Section();
        section.setName("Following feed");
        section.setSlug("following-feed");
        section = sectionRepository.save(section);

        User follower = feedUser(0);
        User outsider = feedUser(99);
        threadRepository.save(thread(section.getId(), outsider.getId(), "Outsider", "x", "NORMAL", "2025-02-01T00:00:00Z"));
        for (int i = 1; i <= 51; i++) {
            User author = feedUser(i);
            UserFollow follow = new UserFollow();
            follow.setFollowerId(follower.getId());
            follow.setFollowingId(author.getId());
            entityManager.persist(follow);
            threadRepository.save(thread(section.getId(), author.getId(), "Followed " + i, "x", "NORMAL", "2025-01-01T00:00:00Z"));
        }
        threadRepository.save(thread(section.getId(), outsider.getId(), "Deleted", "x", "DELETED", "2025-03-01T00:00:00Z"));
        entityManager.flush();

        Page<com.example.demo.threads.dto.ThreadFeedView> first = threadRepository.findFollowingFeed(follower.getId(), PageRequest.of(0, 10));
        Page<com.example.demo.threads.dto.ThreadFeedView> last = threadRepository.findFollowingFeed(follower.getId(), PageRequest.of(5, 10));
        assertThat(first.getTotalElements()).isEqualTo(51);
        assertThat(first.getContent()).hasSize(10);
        assertThat(first.getContent().get(0).getTitle()).isEqualTo("Followed 51");
        assertThat(last.getContent()).hasSize(1);
        assertThat(last.getContent().get(0).getTitle()).isEqualTo("Followed 1");
    }

    private User feedUser(int number) {
        User user = new User();
        user.setUsername("feed" + number);
        user.setEmail("feed" + number + "@example.com");
        user.setPhone(String.format("139%08d", number));
        user.setPasswordHash("hash");
        return userRepository.save(user);
    }

    @Test
    void discovery_ranking_and_following_exclude_both_block_directions_before_counting_and_paging() {
        Section section = new Section();
        section.setName("Visibility");
        section.setSlug("visibility");
        long sectionId = sectionRepository.save(section).getId();
        long viewer = feedUser(0).getId();
        long blockedByMe = feedUser(1).getId();
        long blockedMe = feedUser(2).getId();
        long allowed = feedUser(3).getId();
        for (long author : List.of(blockedByMe, blockedMe, allowed)) {
            UserFollow follow = new UserFollow();
            follow.setFollowerId(viewer);
            follow.setFollowingId(author);
            entityManager.persist(follow);
        }
        threadRepository.save(thread(sectionId, blockedByMe, "block-probe outgoing", "x", "NORMAL", "2025-02-04T00:00:00Z"));
        threadRepository.save(thread(sectionId, blockedMe, "block-probe incoming", "x", "NORMAL", "2025-02-03T00:00:00Z"));
        Thread recent = threadRepository.save(thread(sectionId, allowed, "block-probe recent", "x", "NORMAL", "2025-02-02T00:00:00Z"));
        Thread older = threadRepository.save(thread(sectionId, allowed, "block-probe older", "x", "NORMAL", "2025-02-01T00:00:00Z"));
        entityManager.flush();
        social.setBlocked(viewer, blockedByMe, true);
        social.setBlocked(blockedMe, viewer, true);
        var one = PageRequest.of(0, 1);

        var search = threadRepository.searchNewestView("block-probe", null, sectionId, viewer, one);
        assertThat(search.getTotalElements()).isEqualTo(2);
        assertThat(search.getContent()).extracting(ThreadQueryView::getId).containsExactly(recent.getId());
        assertThat(threadRepository.searchNewestView("block-probe", null, sectionId, one).getTotalElements()).isEqualTo(4);
        var userSearch = userRepository.searchPublic("feed", true, false, viewer, PageRequest.of(0, 4));
        assertThat(userSearch.getContent()).extracting(User::getId).containsExactlyInAnyOrder(viewer, allowed);
        var ranking = threadRepository.rankingView(sectionId, viewer, one);
        assertThat(ranking.getTotalElements()).isEqualTo(2);
        assertThat(ranking.getContent()).extracting(ThreadRankingView::getId).containsExactly(recent.getId());
        var sectionPreview = previews.findLatestBySectionIds(List.of(sectionId), viewer);
        assertThat(sectionPreview).extracting(ThreadSectionPreviewRepository.PreviewRow::threadId)
                .containsExactly(recent.getId().toString(), older.getId().toString());
        assertThat(sectionPreview).extracting(ThreadSectionPreviewRepository.PreviewRow::total).containsOnly(2L);
        var following = threadRepository.findFollowingFeed(viewer, one);
        assertThat(following.getTotalElements()).isEqualTo(2);
        assertThat(following.getContent()).extracting(ThreadFeedView::getId).containsExactly(recent.getId());
        assertThat(threadRepository.findFollowingFeedOlder(viewer, recent.getCreatedAt(), recent.getId(), one))
                .extracting(ThreadFeedView::getId).containsExactly(older.getId());
        assertThat(threadRepository.findFollowingFeedNewer(viewer, older.getCreatedAt(), older.getId(), one))
                .extracting(ThreadFeedView::getId).containsExactly(recent.getId());

        social.setBlocked(viewer, blockedByMe, false);
        assertThat(threadRepository.countFollowingFeed(viewer)).isEqualTo(3);
        assertThat(threadRepository.findFollowingFeed(viewer, one).getContent()).extracting(ThreadFeedView::getAuthorId)
                .containsExactly(blockedByMe);
    }

    @Test
    void searchNewestView_should_filter_by_status_and_return_projection_fields() {
        Section section = new Section();
        section.setName("Tech Projection");
        section.setSlug("tech-projection");
        section = sectionRepository.save(section);

        User user = new User();
        user.setUsername("alice");
        user.setEmail("alice@example.com");
        user.setPhone("13000000000");
        user.setPasswordHash("hash");
        user = userRepository.save(user);

        UserProfile profile = new UserProfile();
        profile.setUserId(user.getId());
        profile.setNickname("Alice");
        profile.setAvatarUrl("/uploads/avatar.png");
        entityManager.persist(profile);
        entityManager.flush();

        Thread normalOld = thread(section.getId(), user.getId(), "Old", "hello", "NORMAL", "2025-01-01T00:00:00Z");
        threadRepository.save(normalOld);

        Thread deletedNew = thread(section.getId(), user.getId(), "New but deleted", "hello", "DELETED", "2025-01-03T00:00:00Z");
        threadRepository.save(deletedNew);

        Thread normalNew = thread(section.getId(), user.getId(), "New", "world", "NORMAL", "2025-01-02T00:00:00Z");
        threadRepository.save(normalNew);
        entityManager.persist(post(normalNew.getId(), user.getId(), "reply 1"));
        entityManager.persist(post(normalNew.getId(), user.getId(), "reply 2"));
        entityManager.flush();

        Page<ThreadQueryView> page = threadRepository.searchNewestView(null, null, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent().get(0).getTitle()).isEqualTo("New");
        assertThat(page.getContent().get(0).getSectionName()).isEqualTo("Tech Projection");
        assertThat(page.getContent().get(0).getAuthorUsername()).isEqualTo("alice");
        assertThat(page.getContent().get(0).getAuthorNickname()).isEqualTo("Alice");
        assertThat(page.getContent().get(0).getAuthorAvatar()).isEqualTo("/uploads/avatar.png");
        assertThat(page.getContent().get(0).getReplyCount()).isEqualTo(2L);
        assertThat(page.getContent().get(1).getTitle()).isEqualTo("Old");
    }

    @Test
    void searchNewestView_should_support_q_filter_case_insensitive() {
        Section section = new Section();
        section.setName("Tech Query");
        section.setSlug("tech-query");
        section = sectionRepository.save(section);

        User user = new User();
        user.setUsername("bob");
        user.setEmail("bob@example.com");
        user.setPhone("13000000001");
        user.setPasswordHash("hash");
        user = userRepository.save(user);

        threadRepository.save(thread(section.getId(), user.getId(), "Hello Java", "abc", "NORMAL", "2025-01-01T00:00:00Z"));
        threadRepository.save(thread(section.getId(), user.getId(), "Other", "Vue", "NORMAL", "2025-01-02T00:00:00Z"));

        Page<ThreadQueryView> page = threadRepository.searchNewestView("java", null, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getTitle()).isEqualTo("Hello Java");
    }

    @Test
    void searchNewestView_should_page_same_timestamp_by_id_desc_without_hidden_or_nonmatching_rows() {
        Section section = new Section();
        section.setName("Stable Search");
        section.setSlug("stable-search");
        section = sectionRepository.save(section);

        User user = new User();
        user.setUsername("stable-search-user");
        user.setEmail("stable-search@example.com");
        user.setPhone("13000000004");
        user.setPasswordHash("hash");
        user = userRepository.save(user);

        String createdAt = "2025-01-01T00:00:00Z";
        Thread oldestMatch = thread(section.getId(), user.getId(), "Needle oldest", "needle", "NORMAL", createdAt);
        oldestMatch = threadRepository.save(oldestMatch);
        Thread middleMatch = thread(section.getId(), user.getId(), "Needle middle", "needle", "NORMAL", createdAt);
        middleMatch = threadRepository.save(middleMatch);
        Thread newestMatch = thread(section.getId(), user.getId(), "Needle newest", "needle", "NORMAL", createdAt);
        newestMatch = threadRepository.save(newestMatch);
        threadRepository.save(thread(section.getId(), user.getId(), "Needle hidden", "needle", "DELETED", createdAt));
        threadRepository.save(thread(section.getId(), user.getId(), "Other visible", "unrelated", "NORMAL", createdAt));
        entityManager.flush();

        Page<ThreadQueryView> firstPage = threadRepository.searchNewestView("needle", null, PageRequest.of(0, 2));
        Page<ThreadQueryView> secondPage = threadRepository.searchNewestView("needle", null, PageRequest.of(1, 2));

        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(secondPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.getContent()).extracting(ThreadQueryView::getId)
                .containsExactly(newestMatch.getId(), middleMatch.getId());
        assertThat(secondPage.getContent()).extracting(ThreadQueryView::getId)
                .containsExactly(oldestMatch.getId());
        assertThat(List.of(
                firstPage.getContent().get(0).getId(),
                firstPage.getContent().get(1).getId(),
                secondPage.getContent().get(0).getId()))
                .containsExactly(newestMatch.getId(), middleMatch.getId(), oldestMatch.getId());
    }

    @Test
    void rankingView_should_order_by_reply_and_like_weight() {
        Section section = new Section();
        section.setName("Tech Ranking");
        section.setSlug("tech-ranking");
        section = sectionRepository.save(section);

        User user = new User();
        user.setUsername("carol");
        user.setEmail("carol@example.com");
        user.setPhone("13000000002");
        user.setPasswordHash("hash");
        user = userRepository.save(user);

        User liker = new User();
        liker.setUsername("dan");
        liker.setEmail("dan@example.com");
        liker.setPhone("13000000003");
        liker.setPasswordHash("hash");
        liker = userRepository.save(liker);

        Thread replyHeavy = thread(section.getId(), user.getId(), "Reply heavy", "a", "NORMAL", "2025-01-01T00:00:00Z");
        replyHeavy = threadRepository.save(replyHeavy);
        Thread likeHeavy = thread(section.getId(), user.getId(), "Like heavy", "b", "NORMAL", "2025-01-02T00:00:00Z");
        likeHeavy = threadRepository.save(likeHeavy);

        entityManager.persist(post(replyHeavy.getId(), user.getId(), "reply 1"));
        entityManager.persist(post(replyHeavy.getId(), user.getId(), "reply 2"));
        entityManager.persist(like(likeHeavy.getId(), liker.getId()));
        entityManager.flush();

        Page<ThreadRankingView> page = threadRepository.rankingView(section.getId(), PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent().get(0).getTitle()).isEqualTo("Reply heavy");
        assertThat(page.getContent().get(0).getReplyCount()).isEqualTo(2);
        assertThat(page.getContent().get(0).getLikeCount()).isEqualTo(0);
        assertThat(page.getContent().get(0).getHotScore()).isEqualTo(4);
        assertThat(page.getContent().get(1).getTitle()).isEqualTo("Like heavy");
        assertThat(page.getContent().get(1).getHotScore()).isEqualTo(3);
    }

    private Thread thread(Long sectionId, Long authorId, String title, String content, String status, String createdAt) {
        Thread thread = new Thread();
        thread.setSectionId(sectionId);
        thread.setAuthorId(authorId);
        thread.setTitle(title);
        thread.setContentMd(content);
        thread.setStatus(status);
        thread.setCreatedAt(Instant.parse(createdAt));
        thread.setUpdatedAt(Instant.parse(createdAt));
        return thread;
    }

    private Post post(Long threadId, Long authorId, String content) {
        Post post = new Post();
        post.setThreadId(threadId);
        post.setAuthorId(authorId);
        post.setContentMd(content);
        post.setStatus("NORMAL");
        return post;
    }

    private ThreadLike like(Long threadId, Long userId) {
        ThreadLike like = new ThreadLike();
        like.setThreadId(threadId);
        like.setUserId(userId);
        return like;
    }
}
