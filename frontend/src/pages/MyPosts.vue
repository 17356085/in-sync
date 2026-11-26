<script setup lang="ts">
import { onMounted } from 'vue'
import { listMyPosts, deletePost } from '@/api/my'
import { formatRelativeTime } from '@/composables/time'
import { useSectionOptions } from '@/composables/useSectionOptions'
import { useOwnedContentList } from '@/composables/useOwnedContentList'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { markdownExcerpt } from '@/utils/markdownExcerpt'
import type { Id, Post } from '@/types'

interface MyPostItem extends Post {
  threadTitle?: string
  sectionId?: Id
  sectionName?: string
}

const {
  query,
  loading,
  error,
  deleteError,
  list,
  inputPage,
  showDeleteConfirm,
  deleting,
  totalPages,
  deleteDialogTitle,
  deleteDialogMessage,
  deleteConfirmText,
  load,
  retryLoad,
  askRemove,
  confirmDelete,
  cancelDelete,
  prevPage,
  nextPage,
  goToInputPage,
} = useOwnedContentList<MyPostItem>({
  initialSort: 'createdAt',
  fetchPage: listMyPosts,
  deleteItem: deletePost,
  messages: {
    loadError: '加载我的评论失败',
    loginRequired: '请登录后再加载我的评论',
    sessionChanged: '账号状态已变更，请刷新页面后重试',
    deleteError: '删除评论失败，请检查网络后重试',
    confirmTitle: '删除评论',
    confirmMessage: '确定删除该评论？删除后不可恢复',
  },
})

const { sections, sectionsLoading, sectionsError, loadSections } = useSectionOptions()

onMounted(() => {
  void loadSections()
})

function excerpt(item: MyPostItem): string {
  return markdownExcerpt(item.content || item.contentMd, 180) || '暂无评论内容'
}

function contextLink(item: MyPostItem): string {
  return `/threads/${item.threadId}#post-${item.id}`
}
</script>

<template>
  <section class="ui-page owned-content owned-content--posts">
    <header class="ui-page-header owned-content__header">
      <div>
        <p class="owned-content__eyebrow">个人内容</p>
        <h1 class="ui-title">我的评论</h1>
        <p class="ui-description">回看你参与过的讨论，并快速定位上下文。</p>
      </div>
      <div class="owned-content__filters">
        <select v-model="query.sort" class="ui-field w-auto" aria-label="评论排序" @change="query.page=1; load()">
          <option value="createdAt">最新发布</option>
          <option value="updatedAt">最近更新</option>
        </select>
        <select v-model="query.sectionId" class="ui-field w-auto" aria-label="按分区筛选" @change="query.page=1; load()">
          <option value="">全部分区</option>
          <option v-for="s in sections" :key="s.id" :value="String(s.id)">{{ s.name || ('#' + s.id) }}</option>
        </select>
        <span v-if="sectionsLoading" class="ui-muted text-xs" role="status" aria-live="polite">正在加载分区...</span>
        <div v-else-if="sectionsError" class="ui-error flex flex-wrap items-center gap-2 text-xs" role="alert" aria-live="assertive">
          <span>{{ sectionsError }}</span>
          <button type="button" class="ui-button min-h-11 px-3 py-1 text-xs" @click="loadSections">重试加载分区</button>
        </div>
      </div>
    </header>

    <section class="ui-panel owned-content__panel overflow-hidden">
      <div class="ui-toolbar">
        <label class="owned-content__search">
          <span class="sr-only">搜索我的评论</span>
          <svg class="owned-content__search-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><circle cx="10.8" cy="10.8" r="5.8" stroke-width="1.7" /><path d="m15.2 15.2 4.2 4.2" stroke-width="1.7" stroke-linecap="round" /></svg>
          <input v-model="query.q" class="ui-field" placeholder="搜索我的评论..." aria-label="搜索我的评论" @keyup.enter="query.page=1; load()" />
        </label>
        <button type="button" class="ui-button-primary" @click="query.page=1; load()"><svg class="owned-content__button-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><circle cx="10.8" cy="10.8" r="5.8" stroke-width="1.7" /><path d="m15.2 15.2 4.2 4.2" stroke-width="1.7" stroke-linecap="round" /></svg>搜索</button>
      </div>

      <div v-if="loading" class="ui-empty" role="status">正在加载...</div>
      <template v-else>
        <div v-if="error" class="ui-error m-4 flex flex-wrap items-center justify-between gap-3" role="alert">
          <span>{{ error }}</span>
          <button type="button" class="ui-button min-h-11" :disabled="loading" @click="retryLoad">重试</button>
        </div>
      </template>
      <div v-if="!loading && !error && (list.items || []).length === 0" class="ui-empty" role="status">
        <h2>暂无评论</h2>
        <p>发表评论后，你的回复会出现在这里。</p>
        <router-link to="/discover" class="ui-button-primary mt-4">去发现帖子</router-link>
      </div>
      <ul v-else-if="!loading && (list.items || []).length > 0">
        <li v-for="item in (list.items||[])" :key="item.id" class="ui-list-row">
          <div class="min-w-0">
            <div class="mb-2 flex flex-wrap items-center gap-2 text-xs text-[var(--ui-muted)]">
              <span v-if="item.sectionName || item.sectionId" class="ui-tag">{{ item.sectionName || ('#' + item.sectionId) }}</span>
              <span>发布 {{ formatRelativeTime(item.createdAt) }}</span>
              <span v-if="item.updatedAt && item.updatedAt !== item.createdAt">编辑 {{ formatRelativeTime(item.updatedAt) }}</span>
            </div>
            <router-link :to="contextLink(item)" class="block">
              <h2 class="line-clamp-1 text-sm font-semibold text-[var(--ui-ink)] hover:text-[var(--ui-accent)]">RE: {{ item.threadTitle || ('#' + item.threadId) }}</h2>
            </router-link>
            <p class="mt-2 line-clamp-3 whitespace-pre-wrap break-words text-sm leading-6 text-[var(--ui-muted)]">{{ excerpt(item) }}</p>
            <div class="mt-3 flex flex-wrap items-center gap-3 text-xs text-[var(--ui-muted)]">
              <span v-if="item.replyToPostId">回复 #{{ item.replyToPostId }}</span>
              <span v-if="item.parentAuthorNickname || item.parentAuthorUsername">回复 @{{ item.parentAuthorNickname || item.parentAuthorUsername }}</span>
              <span>点赞 {{ Number(item.likeCount || 0) }}</span>
            </div>
          </div>
          <div class="mt-4 flex flex-wrap items-center justify-between gap-2 border-t border-[var(--ui-border)] pt-3">
            <div class="text-xs text-[var(--ui-muted)]">ID: {{ item.id }}</div>
            <div class="flex flex-wrap items-center gap-2">
              <router-link :to="contextLink(item)" class="ui-button"><svg class="owned-content__button-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M5 12s2.6-5 7-5 7 5 7 5-2.6 5-7 5-7-5-7-5Z" stroke-width="1.7" stroke-linejoin="round" /><circle cx="12" cy="12" r="1.8" stroke-width="1.7" /></svg>查看上下文</router-link>
              <router-link :to="'/threads/' + item.threadId" class="ui-button"><svg class="owned-content__button-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M5 6.5A2.5 2.5 0 0 1 7.5 4h9A2.5 2.5 0 0 1 19 6.5v6a2.5 2.5 0 0 1-2.5 2.5h-4.1L8 19v-4H7.5A2.5 2.5 0 0 1 5 12.5v-6Z" stroke-width="1.7" stroke-linejoin="round" /></svg>查看帖子</router-link>
              <button type="button" class="ui-button border-red-200 text-red-600 hover:bg-red-50 dark:border-red-900/60 dark:text-red-300 dark:hover:bg-red-950/30" @click="askRemove(item.id)">删除</button>
            </div>
          </div>
        </li>
      </ul>

      <footer class="flex flex-col gap-3 border-t border-[var(--ui-border)] px-4 py-4 text-sm sm:flex-row sm:items-center sm:justify-between sm:px-6">
        <div class="text-xs text-[var(--ui-muted)]">共 {{ list.total || 0 }} 条 · 每页 {{ query.size }} 条</div>
        <div class="ui-pagination-controls">
          <button type="button" class="ui-button" :disabled="loading || (query.page || 1) <= 1" @click="prevPage">上一页</button>
          <label class="ui-page-position ui-muted text-sm">
            <span>第</span>
            <input v-model="inputPage" aria-label="页码" class="ui-field text-center" inputmode="numeric" @keyup.enter="goToInputPage" @blur="goToInputPage" />
            <span>/ {{ totalPages }} 页</span>
          </label>
          <button type="button" class="ui-button" :disabled="loading || (query.page || 1) >= totalPages" @click="nextPage">下一页</button>
        </div>
      </footer>
    </section>
    <div v-if="deleteError" class="ui-error mt-3" role="alert">{{ deleteError }}</div>
    <ConfirmDialog
      v-if="showDeleteConfirm"
      :title="deleteDialogTitle"
      :message="deleteDialogMessage"
      :confirm-text="deleteConfirmText"
      :danger="true"
      :loading="deleting"
      @confirm="confirmDelete"
      @cancel="cancelDelete"
    />
  </section>
</template>

<style scoped>
.owned-content__header { align-items: flex-end; }

.owned-content__eyebrow {
  margin-bottom: 2px;
  color: var(--ui-accent);
  font-size: .75rem;
  font-weight: 700;
  letter-spacing: .08em;
}

.owned-content__filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.owned-content__panel .ui-toolbar { align-items: center; }

.owned-content__search {
  position: relative;
  display: flex;
  min-width: min(100%, 18rem);
  flex: 1;
  align-items: center;
}

.owned-content__search .ui-field { padding-left: 38px; }

.owned-content__search-icon {
  position: absolute;
  left: 12px;
  z-index: 1;
  width: 18px;
  height: 18px;
  color: var(--ui-muted);
}

.owned-content__button-icon { width: 17px; height: 17px; flex: 0 0 auto; }
.owned-content__panel .ui-list-row { padding-block: 18px; }

@media (max-width: 640px) {
  .owned-content__header { align-items: flex-start; }
  .owned-content__filters { width: 100%; justify-content: flex-start; }
  .owned-content__filters .ui-field { flex: 1; }
}
</style>
