<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getUserProfile, listUserFollowers, listUserFollowing } from '@/api/users'
import { normalizeImageUrl } from '@/utils/image'
import { safeBack as navigateBackSafely } from '@/utils/router'
import type { PageResult, User, UserProfile } from '@/types'

type RelationType = 'followers' | 'following'

const route = useRoute()
const router = useRouter()

const userId = computed(() => String(Array.isArray(route.params.id) ? route.params.id[0] : route.params.id || ''))
const relationType = computed<RelationType>(() => route.name === 'user-followers' ? 'followers' : 'following')
const title = computed(() => relationType.value === 'followers' ? '粉丝' : '关注')

const loading = ref(false)
const error = ref('')
const profile = ref<(UserProfile & Partial<User>) | null>(null)
const profileLoading = ref(false)
const profileError = ref('')
const list = ref<PageResult<User>>({ items: [], page: 1, size: 20, total: 0 })
const page = ref(1)
const size = ref(20)
const inputPage = ref('1')

type RequestContext = {
  userId: string
  relationType: RelationType
  page: number
  size: number
  seq: number
}

let profileRequestSeq = 0
let relationRequestSeq = 0
let relationLoadScheduled = false
let disposed = false

const totalPages = computed(() => Math.max(1, Math.ceil(Number(list.value.total || 0) / Number(size.value || 20))))
const ownerName = computed(() => profile.value?.nickname || profile.value?.username || `用户 ${userId.value}`)

function displayName(u: User): string {
  return u.nickname || u.username
}

function avatarUrl(u: User): string {
  return normalizeImageUrl(u.avatarUrl || `https://api.dicebear.com/7.x/initials/svg?seed=${encodeURIComponent(displayName(u) || 'U')}`)
}

function createEmptyList(requestedPage = 1, requestedSize = size.value): PageResult<User> {
  return { items: [], page: requestedPage, size: requestedSize, total: 0 }
}

function isCurrentProfile(context: RequestContext): boolean {
  return !disposed && context.seq === profileRequestSeq && context.userId === userId.value
}

function isCurrentRelation(context: RequestContext): boolean {
  return !disposed
    && context.seq === relationRequestSeq
    && context.userId === userId.value
    && context.relationType === relationType.value
    && context.page === page.value
    && context.size === size.value
}

async function loadProfile(): Promise<void> {
  if (disposed || !userId.value || profileLoading.value) return
  const context: RequestContext = {
    userId: userId.value,
    relationType: relationType.value,
    page: page.value,
    size: size.value,
    seq: ++profileRequestSeq,
  }
  profileLoading.value = true
  profileError.value = ''
  try {
    const data = await getUserProfile(context.userId)
    if (!isCurrentProfile(context)) return
    profile.value = data || null
  } catch (_) {
    if (isCurrentProfile(context)) profileError.value = '加载用户资料失败'
  } finally {
    if (isCurrentProfile(context)) profileLoading.value = false
  }
}

async function loadRelation(): Promise<void> {
  if (disposed || !userId.value || loading.value) return
  const context: RequestContext = {
    userId: userId.value,
    relationType: relationType.value,
    page: page.value,
    size: size.value,
    seq: ++relationRequestSeq,
  }
  loading.value = true
  error.value = ''
  try {
    const data = context.relationType === 'followers'
      ? await listUserFollowers(context.userId, { page: context.page, size: context.size })
      : await listUserFollowing(context.userId, { page: context.page, size: context.size })
    if (!isCurrentRelation(context)) return
    list.value = data
  } catch (_) {
    if (isCurrentRelation(context)) error.value = `加载${title.value}列表失败`
  } finally {
    if (isCurrentRelation(context)) loading.value = false
  }
}

function scheduleRelationLoad(): void {
  if (relationLoadScheduled) return
  relationLoadScheduled = true
  queueMicrotask(() => {
    relationLoadScheduled = false
    if (!disposed) void loadRelation()
  })
}

function retryProfile(): void {
  void loadProfile()
}

function retryRelation(): void {
  void loadRelation()
}

function setPage(nextPage: number): void {
  if (disposed || loading.value || !Number.isSafeInteger(nextPage) || nextPage < 1) return
  const target = Math.min(Math.max(1, nextPage), totalPages.value)
  if (target === page.value) return
  page.value = target
  void loadRelation()
}

function goToInputPage(): void {
  if (disposed || loading.value) {
    inputPage.value = String(page.value || 1)
    return
  }
  const raw = String(inputPage.value || '').trim()
  if (!raw || !/^\d+$/.test(raw)) {
    inputPage.value = String(page.value || 1)
    return
  }
  const parsed = Number(raw)
  if (!Number.isSafeInteger(parsed) || parsed < 1) {
    inputPage.value = String(page.value || 1)
    return
  }
  setPage(parsed)
  inputPage.value = String(page.value || 1)
}

function safeBack(): void {
  navigateBackSafely(router)
}

watch(page, (val) => {
  inputPage.value = String(val || 1)
}, { immediate: true })

watch(
  [() => userId.value, () => relationType.value],
  ([nextUserId, nextRelationType], [previousUserId, previousRelationType]) => {
    const normalizedNextUserId = String(nextUserId || '')
    const normalizedPreviousUserId = String(previousUserId || '')
    const userChanged = normalizedNextUserId !== normalizedPreviousUserId
    const relationChanged = nextRelationType !== previousRelationType

    if (!userChanged && !relationChanged) return

    relationRequestSeq += 1
    list.value = createEmptyList(1, size.value)
    error.value = ''
    loading.value = false

    if (userChanged) {
      profileRequestSeq += 1
      profile.value = null
      profileError.value = ''
      profileLoading.value = false
      page.value = 1
      inputPage.value = '1'
      void loadProfile()
    } else {
      page.value = 1
      inputPage.value = '1'
    }

    scheduleRelationLoad()
  },
  { immediate: true, flush: 'sync' },
)

onUnmounted(() => {
  disposed = true
  profileRequestSeq += 1
  relationRequestSeq += 1
})
</script>

<template>
  <section class="ui-page user-relations">
    <header class="ui-page-header user-relations__header">
      <div class="flex min-w-0 items-center gap-3">
        <button type="button" class="ui-button user-relations__back shrink-0 px-3" title="返回" aria-label="返回上一页" @click="safeBack">
          <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" class="h-5 w-5">
            <path fill-rule="evenodd" d="M7.22 12.53a.75.75 0 0 1 0-1.06l5.25-5.25a.75.75 0 1 1 1.06 1.06L9.81 11.5H20.25a.75.75 0 0 1 0 1.5H9.81l3.72 4.22a.75.75 0 1 1-1.06 1.06l-5.25-5.25Z" clip-rule="evenodd" />
          </svg>
        </button>
        <div class="min-w-0">
          <p class="user-relations__eyebrow">社区关系</p>
          <h1 class="ui-title truncate">{{ ownerName }} 的{{ title }}</h1>
          <p class="ui-description">共 {{ list.total || 0 }} 人</p>
          <p v-if="profileError" class="mt-1 flex items-center gap-2 text-xs text-[var(--ui-danger)]" role="alert">
            <span>用户资料加载失败</span>
            <button
              type="button"
              class="ui-button px-2 py-1 text-xs"
              aria-label="重试加载用户资料"
              :disabled="profileLoading"
              @click="retryProfile"
            >
              重试
            </button>
          </p>
        </div>
      </div>
      <nav class="user-relations__switcher" aria-label="用户关系">
        <router-link
          :to="{ name: 'user-following', params: { id: userId } }"
          class="user-relations__switch"
          :class="relationType === 'following' ? 'bg-[var(--ui-surface)] text-[var(--ui-accent)]' : 'text-[var(--ui-muted)] hover:text-[var(--ui-ink)]'"
        >
          关注
        </router-link>
        <router-link
          :to="{ name: 'user-followers', params: { id: userId } }"
          class="user-relations__switch"
          :class="relationType === 'followers' ? 'bg-[var(--ui-surface)] text-[var(--ui-accent)]' : 'text-[var(--ui-muted)] hover:text-[var(--ui-ink)]'"
        >
          粉丝
        </router-link>
      </nav>
    </header>

    <section class="ui-panel user-relations__panel overflow-hidden">
      <div v-if="loading" class="ui-empty" role="status">正在加载...</div>
      <div v-else-if="error" class="ui-error m-4 flex items-center justify-between gap-3" role="alert">
        <span>{{ error }}</span>
        <button
          type="button"
          class="ui-button shrink-0 px-2 py-1 text-xs"
          :aria-label="`重试加载${title}列表`"
          @click="retryRelation"
        >
          重试
        </button>
      </div>
      <div v-else-if="(list.items || []).length === 0" class="ui-empty" role="status">
        <h2>{{ page > 1 ? '当前页暂无' : '暂无' }}{{ title }}</h2>
      </div>

      <ul v-else class="user-relations__list">
        <li v-for="u in list.items" :key="u.id" class="ui-list-row user-relations__row">
          <router-link :to="`/users/${u.id}`" class="flex min-w-0 items-center gap-3">
            <img :src="avatarUrl(u)" alt="" class="h-11 w-11 shrink-0 rounded-full object-cover" />
            <div class="min-w-0 flex-1">
              <div class="truncate text-sm font-semibold text-[var(--ui-ink)]">{{ displayName(u) }}</div>
              <div class="mt-0.5 truncate text-xs text-[var(--ui-muted)]">@{{ u.username }}</div>
            </div>
            <span class="user-relations__open" aria-hidden="true"><span>查看主页</span><svg viewBox="0 0 24 24" fill="none" stroke="currentColor"><path d="m9 5 7 7-7 7" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" /></svg></span>
          </router-link>
        </li>
      </ul>

      <div v-if="!loading && !error && (page > 1 || (list.items || []).length > 0)" class="flex flex-col gap-3 border-t border-[var(--ui-border)] px-4 py-4 text-sm sm:flex-row sm:items-center sm:justify-between sm:px-6">
        <div class="text-xs text-[var(--ui-muted)]">共 {{ list.total || 0 }} 人 · 每页 {{ size }} 人</div>
        <div class="ui-pagination-controls">
          <button type="button" class="ui-button" :disabled="loading || page <= 1" @click="setPage(page - 1)">上一页</button>
          <label class="ui-page-position ui-muted text-sm">
            <span>第</span>
            <input v-model="inputPage" aria-label="页码" class="ui-field text-center" inputmode="numeric" @keyup.enter="goToInputPage" @blur="goToInputPage" />
            <span>/ {{ totalPages }} 页</span>
          </label>
          <button type="button" class="ui-button" :disabled="loading || page >= totalPages" @click="setPage(page + 1)">下一页</button>
        </div>
      </div>
    </section>
  </section>
 </template>

<style scoped>
.user-relations__header { align-items: flex-end; }
.user-relations__eyebrow { margin-bottom: 2px; color: var(--ui-accent); font-size: .75rem; font-weight: 700; letter-spacing: .08em; }
.user-relations__back svg { width: 18px; height: 18px; }
.user-relations__switcher { display: inline-flex; flex-wrap: wrap; gap: 3px; border: 1px solid var(--ui-border); border-radius: 10px; padding: 3px; background: var(--ui-subtle); }
.user-relations__switch { border-radius: 7px; padding: 7px 13px; color: var(--ui-muted); font-size: .875rem; font-weight: 650; text-decoration: none; }
.user-relations__switch:hover { color: var(--ui-ink); }
.user-relations__switch[class*="text-[var(--ui-accent)]"] { background: var(--ui-surface); color: var(--ui-accent); }
.user-relations__row { padding-block: 16px; }
.user-relations__row a { color: inherit; text-decoration: none; }
.user-relations__row a:hover .user-relations__open { color: var(--ui-accent); }
.user-relations__open { display: inline-flex; flex: 0 0 auto; align-items: center; gap: 4px; color: var(--ui-muted); font-size: .75rem; }
.user-relations__open svg { width: 16px; height: 16px; }
@media (min-width: 1280px) {
  .user-relations__list { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .user-relations__row:nth-child(odd):not(:only-child) { border-inline-end: 1px solid var(--ui-border); }
  .user-relations__row:only-child { grid-column: 1 / -1; }
}
@media (max-width: 640px) {
  .user-relations__header { align-items: flex-start; }
  .user-relations__switcher { width: 100%; }
  .user-relations__switch { flex: 1; text-align: center; }
  .user-relations__open span { display: none; }
}
</style>
