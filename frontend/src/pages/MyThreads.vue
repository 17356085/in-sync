<script setup lang="ts">
import ThreadListRow from '@/components/ThreadListRow.vue'
import UiIcon from '@/components/UiIcon.vue'
import { onMounted } from 'vue'
import { listMyThreads, deleteThread } from '@/api/my'
import { formatRelativeTime } from '@/composables/time'
import { useSectionOptions } from '@/composables/useSectionOptions'
import { useOwnedContentList } from '@/composables/useOwnedContentList'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { firstContentImage } from '@/utils/contentImage'
import { markdownExcerpt } from '@/utils/markdownExcerpt'
import type { Thread } from '@/types'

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
} = useOwnedContentList<Thread>({
  initialSort: 'updatedAt',
  fetchPage: listMyThreads,
  deleteItem: deleteThread,
  messages: {
    loadError: '加载我的帖子失败',
    loginRequired: '请登录后再加载我的帖子',
    sessionChanged: '账号状态已变更，请刷新页面后重试',
    deleteError: '删除帖子失败，请检查网络后重试',
    confirmTitle: '删除帖子',
    confirmMessage: '确定删除该帖子？删除后不可恢复',
  },
})

const { sections, sectionsLoading, sectionsError, loadSections } = useSectionOptions()

onMounted(() => {
  void loadSections()
})

function excerpt(item: Thread): string {
  return markdownExcerpt(item.content || item.contentMd, 160) || '暂无内容摘要'
}

</script>

<template>
  <section class="ui-page owned-content owned-content--threads">
    <h1 class="sr-only">我的帖子</h1>
    <section class="ui-panel owned-content__panel overflow-hidden">
      <form class="ui-toolbar owned-content__tools" @submit.prevent="query.page=1; load()">
        <input v-model="query.q" class="ui-field owned-content__search" placeholder="搜索我的帖子" aria-label="搜索我的帖子" />
        <button type="submit" class="ui-icon-button owned-content__submit" aria-label="搜索" title="搜索"><UiIcon name="search" /></button>
        <select v-model="query.sort" class="ui-field w-auto" aria-label="帖子排序" @change="query.page=1; load()">
          <option value="updatedAt">最近更新</option>
          <option value="createdAt">最新创建</option>
        </select>
        <select v-model="query.sectionId" class="ui-field w-auto" aria-label="按分区筛选" @change="query.page=1; load()">
          <option value="">全部分区</option>
          <option v-for="s in sections" :key="s.id" :value="String(s.id)">{{ s.name }}</option>
        </select>
        <span v-if="sectionsLoading" class="sr-only" role="status">正在加载分区...</span>
        <div v-else-if="sectionsError" class="ui-error flex flex-wrap items-center gap-2 text-xs" role="alert" aria-live="assertive">
          <span>{{ sectionsError }}</span>
          <button type="button" class="ui-button min-h-11 px-3 py-1 text-xs" @click="loadSections">重试</button>
        </div>
      </form>

      <div v-if="loading" class="ui-empty" role="status">正在加载...</div>
      <template v-else>
        <div v-if="error" class="ui-error m-4 flex flex-wrap items-center justify-between gap-3" role="alert">
          <span>{{ error }}</span>
          <button type="button" class="ui-button min-h-11" :disabled="loading" @click="retryLoad">重试</button>
        </div>
      </template>
      <div v-if="!loading && !error && (list.items || []).length === 0" class="ui-empty" role="status">
        <h2>暂无帖子</h2>
        <router-link to="/threads/new" class="ui-button-primary mt-4">发布帖子</router-link>
      </div>
      <ul v-else-if="!loading && (list.items || []).length > 0">
        <ThreadListRow v-for="item in (list.items||[])" :key="item.id" :to="'/threads/' + item.id" :title="item.title"
          :excerpt="excerpt(item)" :image-url="firstContentImage(item.content || item.contentMd) || firstContentImage(item.contentHtml)">
          <template #meta>
            <span v-if="item.sectionName || item.sectionId" class="ui-tag">{{ item.sectionName || ('#' + item.sectionId) }}</span>
            <time :datetime="item.createdAt">创建 {{ formatRelativeTime(item.createdAt) }}</time>
            <time v-if="item.updatedAt && item.updatedAt !== item.createdAt" :datetime="item.updatedAt">更新 {{ formatRelativeTime(item.updatedAt) }}</time>
            <span>回复 {{ Number(item.replyCount || 0) }}</span>
            <span>点赞 {{ Number(item.likeCount || 0) }}</span>
          </template>
          <template #actions>
            <div class="text-xs text-[var(--ui-muted)]">ID: {{ item.id }}</div>
            <div class="flex flex-wrap items-center gap-2">
              <router-link :to="'/threads/' + item.id" class="ui-icon-button" aria-label="查看帖子" title="查看帖子"><UiIcon name="eye" /><span class="sr-only">查看</span></router-link>
              <router-link :to="'/threads/' + item.id + '/edit'" class="ui-icon-button" aria-label="编辑帖子" title="编辑帖子"><UiIcon name="edit" /><span class="sr-only">编辑</span></router-link>
              <button type="button" class="ui-icon-button text-[var(--ui-danger)] hover:bg-[var(--ui-danger-soft)]" aria-label="删除" title="删除" @click="askRemove(item.id)"><UiIcon name="trash" /><span class="sr-only">删除</span></button>
            </div>
          </template>
        </ThreadListRow>
      </ul>

      <footer class="flex flex-col gap-3 border-t border-[var(--ui-border)] px-4 py-4 text-sm sm:flex-row sm:items-center sm:justify-between sm:px-6">
        <div class="text-xs text-[var(--ui-muted)]">共 {{ list.total || 0 }} 条 · 每页 {{ query.size }} 条</div>
        <div class="ui-pagination-controls">
          <button type="button" class="ui-icon-button" aria-label="上一页" title="上一页" :disabled="loading || (query.page || 1) <= 1" @click="prevPage">
            <UiIcon name="previous" />
            <span class="sr-only">上一页</span>
          </button>
          <label class="ui-page-position ui-muted text-sm">
            <span>第</span>
            <input v-model="inputPage" aria-label="页码" class="ui-field text-center" inputmode="numeric" @keyup.enter="goToInputPage" @blur="goToInputPage" />
            <span>/ {{ totalPages }} 页</span>
          </label>
          <button type="button" class="ui-icon-button" aria-label="下一页" title="下一页" :disabled="loading || (query.page || 1) >= totalPages" @click="nextPage">
            <UiIcon name="next" />
            <span class="sr-only">下一页</span>
          </button>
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
.owned-content__tools { gap: 8px; }
.owned-content__search { min-width: min(100%, 11rem); flex: 1; }
.owned-content__submit { flex: none; }

@media (max-width: 640px) {
  .owned-content__tools { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); }
  .owned-content__search { grid-area: 1 / 1 / 2 / -1; padding-right: 44px; }
  .owned-content__submit { grid-area: 1 / 2; justify-self: end; }
  .owned-content__tools select { width: 100%; min-width: 0; }
  .owned-content__tools [role="alert"] { grid-column: 1 / -1; }
}
</style>
