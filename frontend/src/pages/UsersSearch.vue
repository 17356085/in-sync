<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listUsers } from '@/api/users'
import { normalizeImageUrl } from '@/utils/image'
import { getSingleQueryValue } from '@/utils/router'
import { formatAbsoluteDate } from '@/composables/time'
import type { User } from '@/types'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const error = ref('')
const items = ref<User[]>([])
const page = ref(1)
const size = ref(20)
const total = ref(0)
const q = ref('')
const inputPage = ref('1')
const totalPages = computed(() => Math.max(1, Math.ceil((Number(total.value) || 0) / (Number(size.value) || 20))))
let loadRequestSeq = 0
let disposed = false

type RouteTarget = {
  q: string
  page: number
  key: string
}

type LoadRecord = {
  requestSeq: number
  target: RouteTarget
  promise: Promise<void>
}

type NavigationAttempt = {
  routeKey: string
  fromPage: number
  targetPage: number
}

let activeLoad: LoadRecord | null = null
let pendingNavigation: NavigationAttempt | null = null

function isCurrentLoad(requestSeq: number): boolean {
  return !disposed && requestSeq === loadRequestSeq
}

function readRouteTarget(): RouteTarget {
  const rq = route.query.q == null ? '' : getSingleQueryValue(route.query.q)
  const rawPage = route.query.page == null ? 1 : Number(getSingleQueryValue(route.query.page))
  const normalizedPage = Number.isSafeInteger(rawPage) && rawPage > 0 ? rawPage : 1
  return {
    q: rq,
    page: normalizedPage,
    key: JSON.stringify([rq, normalizedPage]),
  }
}

function sameLoadTarget(left: RouteTarget, right: RouteTarget): boolean {
  return left.key === right.key
}

async function executeLoad(target: RouteTarget, requestSeq: number): Promise<void> {
  loading.value = true
  error.value = ''
  q.value = target.q
  page.value = target.page
  try {
    const data = await listUsers({ q: target.q, page: target.page, size: size.value, fields: 'username,nickname' })
    if (!isCurrentLoad(requestSeq)) return
    items.value = data.items
    total.value = data.total
    page.value = data.page
    size.value = data.size
  } catch (_) {
    if (isCurrentLoad(requestSeq)) error.value = '加载用户失败'
  } finally {
    if (isCurrentLoad(requestSeq)) loading.value = false
    if (activeLoad?.requestSeq === requestSeq) activeLoad = null
  }
}

function load(): Promise<void> {
  if (disposed) return Promise.resolve()
  const target = readRouteTarget()
  if (loading.value && activeLoad && sameLoadTarget(activeLoad.target, target)) {
    return activeLoad.promise
  }

  const requestSeq = ++loadRequestSeq
  const record: LoadRecord = {
    requestSeq,
    target,
    promise: Promise.resolve(),
  }
  activeLoad = record
  record.promise = executeLoad(target, requestSeq)
  return record.promise
}

const showPagination = computed(() => !loading.value && !error.value && (items.value.length > 0 || page.value > 1))

function setPage(p: number) {
  if (disposed || loading.value || !Number.isSafeInteger(p) || p <= 0) return

  const routeTarget = readRouteTarget()
  const currentPage = Number.isSafeInteger(page.value) && page.value > 0 ? page.value : routeTarget.page
  const next = Math.min(Math.max(1, p), totalPages.value)
  if (!Number.isSafeInteger(next) || next === currentPage) return

  if (
    pendingNavigation
    && pendingNavigation.routeKey === routeTarget.key
    && pendingNavigation.fromPage === currentPage
  ) return

  const attempt: NavigationAttempt = {
    routeKey: routeTarget.key,
    fromPage: currentPage,
    targetPage: next,
  }
  pendingNavigation = attempt

  let pushResult: unknown
  try {
    pushResult = router.push({ name: 'users', query: { ...route.query, page: next } })
  } catch (_) {
    if (pendingNavigation === attempt) pendingNavigation = null
    return
  }

  void Promise.resolve(pushResult).then(
    (result) => {
      if (pendingNavigation !== attempt) return
      // A successful push is confirmed by the route watcher. A resolved
      // navigation failure must release the pending target so it can be retried.
      if (result !== undefined) {
        pendingNavigation = null
      }
    },
    () => {
      if (pendingNavigation !== attempt) return
      pendingNavigation = null
    },
  )
}

function prevPage() {
  setPage(Number(page.value) - 1)
}

function nextPage() {
  setPage(Number(page.value) + 1)
}

function goToInputPage(): void {
  if (disposed || loading.value) return
  const raw = String(inputPage.value || '').trim()
  if (!raw || !/^\d+$/.test(raw)) {
    inputPage.value = String(page.value || 1)
    return
  }
  const parsed = Number(raw)
  if (!Number.isSafeInteger(parsed) || parsed <= 0) {
    inputPage.value = String(page.value || 1)
    return
  }
  setPage(Math.min(Math.max(1, parsed), totalPages.value))
}

onUnmounted(() => {
  disposed = true
  loadRequestSeq += 1
  activeLoad = null
  pendingNavigation = null
})
// A search navigation updates both query and page. Observe them together so
// Vue batches that navigation into one request.
watch([() => route.query.q, () => route.query.page], () => {
  const target = readRouteTarget()
  if (pendingNavigation && (target.key !== pendingNavigation.routeKey || target.page === pendingNavigation.targetPage)) {
    pendingNavigation = null
  }
  void load()
}, { immediate: true })
watch(page, (val) => {
  inputPage.value = String(val || 1)
}, { immediate: true })
</script>

<template>
  <section class="ui-page users-search">
    <header class="users-search__header ui-page-header">
      <div class="min-w-0">
        <p class="users-search__eyebrow">社区成员</p>
        <h1 class="ui-title">搜索用户</h1>
        <p class="ui-description">按昵称或用户名查找同频的朋友。</p>
      </div>
      <div v-if="q || (!loading && !error && total)" class="users-search__summary" aria-live="polite">
        <span v-if="q" class="users-search__query"><span class="sr-only">搜索关键字：</span>{{ q }}</span>
        <span v-if="!loading && !error && total" class="users-search__count">共 {{ total }} 位用户</span>
      </div>
    </header>

    <div v-if="loading" class="ui-panel users-search__state" role="status">
      <div class="ui-skeleton h-10 w-10 rounded-full"></div>
      <div class="ui-skeleton h-4 w-36"></div>
      <span class="sr-only">正在加载...</span>
    </div>

    <div v-else>
      <div v-if="error" class="ui-error flex items-center justify-between gap-3" role="alert">
        <span>{{ error }}</span>
        <button type="button" class="ui-button" @click="load">重试</button>
      </div>
      
      <div v-else-if="items.length === 0" class="ui-panel users-search__state" role="status">
        <svg class="users-search__empty-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true">
          <circle cx="10.8" cy="10.8" r="5.8" stroke-width="1.7" />
          <path d="m15.2 15.2 4.2 4.2M8.5 10.8h4.6M10.8 8.5v4.6" stroke-width="1.7" stroke-linecap="round" />
        </svg>
        <div>
          <h2>{{ page > 1 ? '当前页暂无用户' : '暂无匹配用户' }}</h2>
          <p>{{ page > 1 ? '可返回上一页查看。' : '换个关键词试试。' }}</p>
        </div>
      </div>
      
      <ul v-else class="users-search__results ui-panel" aria-label="用户搜索结果">
        <li v-for="u in items" :key="u.id" class="users-search__result">
          <router-link :to="'/users/' + u.id" class="users-search__person" :aria-label="`查看 ${u.nickname || u.username || '用户'} 的主页`">
            <span class="users-search__avatar" aria-hidden="true">
              <img v-if="u.avatarUrl" :src="normalizeImageUrl(u.avatarUrl)" alt="" />
              <span v-else>{{ String(u.nickname || u.username || 'U').slice(0, 1).toUpperCase() }}</span>
            </span>
            <span class="users-search__details">
              <strong class="truncate">{{ u.nickname || u.username }}</strong>
              <span class="truncate">@{{ u.username }}</span>
              <span class="users-search__date">注册于 {{ formatAbsoluteDate(u.createdAt) || '未知日期' }}</span>
            </span>
            <span class="users-search__open" aria-hidden="true">
              <UiIcon name="next" />
            </span>
          </router-link>
        </li>
      </ul>
      <!-- Pagination -->
      <div v-if="showPagination" class="mt-6 flex flex-col gap-3 border-t border-[var(--ui-border)] pt-4 sm:flex-row sm:items-center sm:justify-between">
        <div class="text-xs text-[var(--ui-muted)]">共 {{ total }} 条 · 每页 {{ size }} 条</div>
        <div class="ui-pagination-controls">
        <button
          class="ui-icon-button"
          aria-label="上一页"
          title="上一页"
          :disabled="page<=1" 
          @click="prevPage"
        >
          <UiIcon name="previous" />
          <span class="sr-only">上一页</span>
        </button>
        <label class="ui-page-position ui-muted text-sm">
          <span>第</span>
          <input
            v-model="inputPage"
            class="ui-field text-center"
            aria-label="页码"
            inputmode="numeric"
            @keyup.enter="goToInputPage"
            @blur="goToInputPage"
          />
          <span>/ {{ totalPages }} 页</span>
        </label>
        <button
          class="ui-icon-button"
          aria-label="下一页"
          title="下一页"
          :disabled="page >= totalPages"
          @click="nextPage"
        >
          <UiIcon name="next" />
          <span class="sr-only">下一页</span>
        </button>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.users-search__header { align-items: flex-end; }

.users-search__eyebrow {
  margin-bottom: 2px;
  color: var(--ui-accent);
  font-size: .75rem;
  font-weight: 700;
  letter-spacing: .08em;
}

.users-search__summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  color: var(--ui-muted);
  font-size: .8rem;
}

.users-search__query,
.users-search__count {
  display: inline-flex;
  align-items: center;
  min-height: 30px;
  border: 1px solid var(--ui-border);
  border-radius: 999px;
  padding: 4px 10px;
  background: var(--ui-surface);
}

.users-search__query { color: var(--ui-accent); }

.users-search__state {
  display: flex;
  min-height: 12rem;
  align-items: center;
  justify-content: center;
  gap: 12px;
  text-align: center;
}

.users-search__state h2 { margin-bottom: 4px; font-size: 1rem; font-weight: 650; }
.users-search__state p { color: var(--ui-muted); font-size: .875rem; }

.users-search__empty-icon {
  width: 42px;
  height: 42px;
  color: var(--ui-muted);
}

.users-search__results { overflow: hidden; }
.users-search__result + .users-search__result { border-top: 1px solid var(--ui-border); }

.users-search__person {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 14px;
  padding: 16px 20px;
  color: var(--ui-ink);
  text-decoration: none;
  transition: background-color 180ms ease-out;
}

.users-search__person:hover { background: var(--ui-subtle); }

.users-search__avatar {
  display: inline-flex;
  width: 48px;
  height: 48px;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border: 1px solid var(--ui-border);
  border-radius: 50%;
  background: var(--ui-accent-soft);
  color: var(--ui-accent);
  font-size: 1.1rem;
  font-weight: 700;
}

.users-search__avatar img { width: 100%; height: 100%; object-fit: cover; }

.users-search__details {
  display: grid;
  min-width: 0;
  flex: 1;
  gap: 2px;
}

.users-search__details > strong { font-size: .95rem; }
.users-search__details > span { color: var(--ui-muted); font-size: .8rem; }
.users-search__details .users-search__date { margin-top: 4px; font-size: .75rem; }

.users-search__open {
  display: inline-flex;
  width: 32px;
  height: 32px;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  color: var(--ui-muted);
}

.users-search__open svg { width: 18px; height: 18px; }

@media (min-width: 1280px) {
  .users-search__results { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .users-search__result { border-bottom: 1px solid var(--ui-border); }
  .users-search__result:nth-child(odd):not(:only-child) { border-inline-end: 1px solid var(--ui-border); }
  .users-search__result:only-child { grid-column: 1 / -1; }
}
@media (max-width: 640px) {
  .users-search__header { align-items: flex-start; }
  .users-search__person { padding-inline: 16px; }
}
</style>
