<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { safeBack as navigateBackSafely } from '@/utils/router'
import Comments from '@/components/Comments.vue'
import UiIcon from '@/components/UiIcon.vue'
import ThreadDetailActions from '@/pages/thread-detail/ThreadDetailActions.vue'
import ThreadDetailContent from '@/pages/thread-detail/ThreadDetailContent.vue'
import ThreadDetailHeader from '@/pages/thread-detail/ThreadDetailHeader.vue'
import ThreadDetailSummary from '@/pages/thread-detail/ThreadDetailSummary.vue'
import { useThreadDetailPage } from '@/pages/thread-detail/useThreadDetailPage'

const route = useRoute()
const router = useRouter()
const { anchorPostId, displayAuthorAvatarUrl, error, load, loading, thread, updateAnchorFromHash, updateThread } = useThreadDetailPage(route)
const commentsRef = ref<{ focusComposer: () => void } | null>(null)

function safeBack(): void {
  navigateBackSafely(router)
}

function viewComments(): void {
  const reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches
  document.getElementById('thread-comments')?.scrollIntoView({ behavior: reducedMotion ? 'auto' : 'smooth', block: 'start' })
}

function writeReply(): void {
  commentsRef.value?.focusComposer()
}

watch(
  () => route.params.id,
  async () => {
    await load()
    updateAnchorFromHash()
  },
  { immediate: true },
)

watch(
  () => route.hash,
  () => {
    updateAnchorFromHash()
  },
)
</script>

<template>
  <div class="ui-page thread-detail-page pb-16 lg:pb-0">
    <div v-if="loading" class="ui-panel thread-detail-state" role="status" aria-live="polite">
      <div class="thread-detail-state-icon" aria-hidden="true"><UiIcon name="activity" /></div>
      <h1>正在加载帖子</h1>
      <p>正在准备正文与评论。</p>
      <div class="mx-auto mt-3 w-full max-w-2xl space-y-3 text-left" aria-hidden="true">
        <div class="ui-skeleton h-6 w-3/4" />
        <div class="ui-skeleton h-4 w-full" />
        <div class="ui-skeleton h-4 w-5/6" />
      </div>
    </div>
    <div v-else-if="error" class="ui-panel thread-detail-state thread-detail-state--error" role="alert">
      <div class="thread-detail-state-icon" aria-hidden="true">!</div>
      <h1>这篇帖子暂时无法打开</h1>
      <p>{{ error }}</p>
      <button type="button" class="ui-button" @click="load"><UiIcon name="refresh" />重试</button>
    </div>
    <div v-else-if="!thread" class="ui-panel thread-detail-state">
      <div class="thread-detail-state-icon" aria-hidden="true">—</div>
      <h1>未找到帖子</h1>
      <p>帖子可能已被删除，或链接已经失效。</p>
    </div>
    <article v-else class="ui-panel thread-detail-article overflow-hidden">
      <ThreadDetailHeader :thread="thread" :display-author-avatar-url="displayAuthorAvatarUrl" @back="safeBack" />
      <ThreadDetailSummary :thread-id="thread.id" />
      <ThreadDetailContent :thread="thread" />
      <ThreadDetailActions :thread="thread" @updated="updateThread" />
    </article>
    <Comments
      v-if="thread?.id"
      ref="commentsRef"
      :thread-id="Number(thread.id)"
      :scroll-to-post-id="anchorPostId"
    />
    <nav v-if="thread?.id" class="mobile-thread-reply" aria-label="评论操作">
      <button type="button" @click="viewComments">查看评论</button>
      <button type="button" @click="writeReply">写回复</button>
    </nav>
  </div>
</template>

<style scoped>
.thread-detail-page {
  width: 100%;
  max-width: 1120px;
  --thread-reading-inset: clamp(1rem, 3vw, 2.5rem);
  margin-inline: 0 auto;
  padding-top: 0.25rem;
}

.thread-detail-article {
  overflow: clip;
  container: article / inline-size;
}

.thread-detail-state {
  display: grid;
  justify-items: center;
  gap: 0.5rem;
  min-height: 18rem;
  padding: 3rem 1rem;
  text-align: center;
}

.thread-detail-state h1 {
  margin: 0;
  color: var(--ui-ink);
  font-size: 1.125rem;
  font-weight: 650;
}

.thread-detail-state p {
  margin: 0;
  color: var(--ui-muted);
  font-size: 0.875rem;
}

.thread-detail-state--error {
  border-color: color-mix(in srgb, var(--ui-accent) 28%, var(--ui-border));
}

.thread-detail-state-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 2.25rem;
  height: 2.25rem;
  border: 1px solid var(--ui-border);
  border-radius: 999px;
  color: var(--ui-accent);
  font-size: 1rem;
  font-weight: 700;
}

.mobile-thread-reply {
  position: fixed;
  right: 0;
  bottom: calc(64px + env(safe-area-inset-bottom));
  left: 0;
  z-index: var(--ui-z-floating);
  display: flex;
  gap: 8px;
  height: 56px;
  padding: 4px 12px;
  border-top: 1px solid var(--ui-border);
  background: color-mix(in srgb, var(--ui-surface) 96%, transparent);
  backdrop-filter: blur(12px);
}

.mobile-thread-reply button {
  min-height: 48px;
  flex: 1;
  border: 1px solid var(--ui-border);
  border-radius: 8px;
  background: var(--ui-surface);
  color: var(--ui-ink);
  font-size: 0.875rem;
  font-weight: 600;
}

.mobile-thread-reply button:last-child {
  border-color: transparent;
  background: var(--ui-primary, var(--ui-accent));
  color: #fff;
}

.dark .mobile-thread-reply button:last-child {
  background: var(--ui-primary, var(--ui-accent));
}

#thread-comments {
  scroll-margin-top: 80px;
}

@media (min-width: 1024px) {
  .mobile-thread-reply {
    display: none;
  }
}

@media (max-width: 639px) {
  .thread-detail-page {
    padding-top: 0;
  }

  .thread-detail-article {
    border-inline: 0;
    border-radius: 0;
  }

  .thread-detail-state {
    min-height: 15rem;
    border-inline: 0;
    border-radius: 0;
  }
}

</style>
