<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import ThreadListRow from '@/components/ThreadListRow.vue'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  captureRecentVisitsScope,
  clearAllRecentVisits,
  getAllRecentVisits,
  isRecentVisitsScopeCurrent,
  pruneExpired,
  removeRecentVisit,
} from '@/composables/useRecentVisits'
import { useAuthStore } from '@/stores/auth'
import { storeToRefs } from 'pinia'
import { listSections } from '@/api/sections'
import { getThread } from '@/api/threads'
import { firstContentImage } from '@/utils/contentImage'
import { markdownExcerpt } from '@/utils/markdownExcerpt'
import { safeBack as navigateBackSafely } from '@/utils/router'
import type { RecentVisit, Section } from '@/types'
import type { RecentVisitsIdentity, RecentVisitsScope } from '@/composables/useRecentVisits'

const router = useRouter()
interface RecentHistoryQuery {
  q: string
  sectionId: string
  page: number
  size: number
}

const items = ref<RecentVisit[]>([])
const query = ref<RecentHistoryQuery>({ q: '', sectionId: '', page: 1, size: 20 })
const inputPage = ref('1')
// 本地输入值：仅在触发搜索后同步到 query.q
const searchText = ref('')
const sections = ref<Section[]>([])
const displayedScope = ref<RecentVisitsScope | null>(null)
const scopeError = ref(false)
const authStore = useAuthStore()
const { isLoggedIn } = storeToRefs(authStore)
const hasValidDisplayedScope = computed(() => {
  const scope = displayedScope.value
  return !!scope && !scopeError.value && isRecentVisitsScopeCurrent(scope, currentIdentity())
})

function currentIdentity(): RecentVisitsIdentity {
  return {
    token: String(authStore.token || ''),
    ownerId: authStore.user?.id ?? authStore.user?.userId ?? null,
  }
}

function clearScopeView(showError: boolean): void {
  items.value = []
  displayedScope.value = null
  scopeError.value = showError
}

function load(): void {
  // 修剪过期记录并加载
  if (!isLoggedIn.value) {
    clearScopeView(false)
    return
  }

  const expected = currentIdentity()
  const scope = captureRecentVisitsScope(expected)
  if (!scope) {
    clearScopeView(true)
    return
  }

  try { pruneExpired(scope) } catch (_) {}
  if (!isRecentVisitsScopeCurrent(scope, currentIdentity())) {
    clearScopeView(true)
    return
  }

  const nextItems = getAllRecentVisits(scope)
  if (!isRecentVisitsScopeCurrent(scope, currentIdentity())) {
    clearScopeView(true)
    return
  }

  displayedScope.value = scope
  items.value = nextItems
  scopeError.value = false
}

// 外部标签页或同窗口侧栏变更只读刷新当前已确认的 scope。不要调用
// load()：它会 pruneExpired 并再次派发 recent-visits-updated，形成写回/递归。
function refreshReadOnly(scope: RecentVisitsScope | null = displayedScope.value): void {
  if (!scope) return
  if (!isRecentVisitsScopeCurrent(scope, currentIdentity())) {
    clearScopeView(true)
    return
  }

  const nextItems = getAllRecentVisits(scope)
  if (!isRecentVisitsScopeCurrent(scope, currentIdentity())) {
    clearScopeView(true)
    return
  }

  displayedScope.value = scope
  items.value = nextItems
  scopeError.value = false
}

async function loadSections(): Promise<void> {
  try {
    const data = await listSections({ size: 200 })
    sections.value = data.items
  } catch (_) {
    sections.value = []
  }
}

function clearAll(): void {
  const scope = displayedScope.value
  if (!scope || !isRecentVisitsScopeCurrent(scope, currentIdentity())) {
    clearScopeView(true)
    return
  }
  clearAllRecentVisits(scope)
  load()
}

function removeOne(item: RecentVisit): void {
  const scope = displayedScope.value
  if (!scope || !isRecentVisitsScopeCurrent(scope, currentIdentity())) {
    clearScopeView(true)
    return
  }
  removeRecentVisit(item, scope)
  load()
}

// 安全返回：若直接通过地址栏进入或无站内来源，则跳转到发现页
function safeBack(): void {
  navigateBackSafely(router)
}

// 仅在点击搜索或按下回车时执行搜索
function applySearch(): void {
  query.value.q = String(searchText.value || '').trim()
  query.value.page = 1
}

function formatRelative(ts: number | string | null | undefined): string {
  const diff = Date.now() - Number(ts || 0)
  const m = Math.floor(diff / 60000)
  if (m < 1) return '刚刚'
  if (m < 60) return `${m} 分钟前`
  const h = Math.floor(m / 60)
  if (h < 24) return `${h} 小时前`
  const d = Math.floor(h / 24)
  return `${d} 天前`
}

function formatVisitedAt(ts: number | string | null | undefined): string {
  const date = new Date(Number(ts || 0))
  if (Number.isNaN(date.getTime())) return ''
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}/${pad(date.getMonth() + 1)}/${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

// 过滤、排序与分页（参考我的帖子/我的评论）
const filteredItems = computed<RecentVisit[]>(() => {
  const q = String(query.value.q || '').trim().toLowerCase()
  const sid = String(query.value.sectionId || '')
  const src = Array.isArray(items.value) ? items.value.slice() : []
  const filtered = src.filter((it) => {
    // 分区过滤（若选择了分区）
    if (sid) {
      const itemSid = String(it.sectionId == null ? '' : it.sectionId)
      if (itemSid !== sid) return false
    }
    // 关键词匹配：标题/名称/路径
    if (!q) return true
    const hay = ((it.title || '') + '\n' + (it.name || '') + '\n' + (it.path || '')).toLowerCase()
    return hay.includes(q)
  })
  // 按时间倒序
  filtered.sort((a, b) => Number(b.ts || 0) - Number(a.ts || 0))
  return filtered
})

const totalPages = computed<number>(() => {
  const size = Number(query.value.size || 20)
  const pages = Math.ceil((filteredItems.value.length || 0) / (size || 20))
  return Math.max(1, pages || 1)
})

const pagedItems = computed<RecentVisit[]>(() => {
  const size = Number(query.value.size || 20)
  const page = Math.min(Math.max(1, Number(query.value.page || 1)), totalPages.value)
  const start = (page - 1) * size
  return filteredItems.value.slice(start, start + size)
})

function visitThreadId(visit: RecentVisit): string {
  return /^\/threads\/([1-9]\d*)\/?(?:[?#]|$)/.exec(visit.path)?.[1] || ''
}

const pageThreadIds = computed(() => [...new Set(pagedItems.value.map(visitThreadId).filter(Boolean))].join(','))
const previews = ref<Record<string, { excerpt: string; image: string }>>({})

watch([pageThreadIds, displayedScope], ([ids, scope], _, onCleanup) => {
  previews.value = {}
  if (!ids || !scope || !isRecentVisitsScopeCurrent(scope, currentIdentity())) return
  const controller = new AbortController()
  onCleanup(() => controller.abort())
  for (const id of ids.split(',')) {
    void getThread(id, controller.signal).then(thread => {
      if (!thread || controller.signal.aborted || !isRecentVisitsScopeCurrent(scope, currentIdentity())) return
      const content = thread.content || thread.contentMd
      previews.value[id] = {
        excerpt: markdownExcerpt(content, 180),
        image: firstContentImage(content) || firstContentImage(thread.contentHtml),
      }
    }).catch(() => {
      // Older, removed or temporarily inaccessible entries still retain their history row.
    })
  }
})

function setPage(p: number): void {
  const target = Math.min(Math.max(1, p), totalPages.value)
  query.value.page = target
}

function prevPage(): void { setPage((query.value.page || 1) - 1) }
function nextPage(): void { setPage((query.value.page || 1) + 1) }

function goToInputPage(): void {
  const raw = String(inputPage.value || '').trim()
  if (!raw || !/^\d+$/.test(raw)) {
    inputPage.value = String(query.value.page || 1)
    return
  }
  setPage(Math.min(Math.max(1, Number(raw)), totalPages.value))
}

function onAuthStateChanged(): void {
  query.value.page = 1
  inputPage.value = '1'

  if (!isLoggedIn.value) {
    clearScopeView(false)
    router.replace({ name: 'discover' })
    return
  }

  load()
}

function onRecentUpdated(): void {
  const scope = displayedScope.value
  if (scope) {
    refreshReadOnly(scope)
    return
  }
  if (!scopeError.value) return
  const recovered = captureRecentVisitsScope(currentIdentity())
  if (!recovered) return
  refreshReadOnly(recovered)
}

function onStorageChanged(event: StorageEvent): void {
  if (event.storageArea !== localStorage) return

  const scope = displayedScope.value
  if (!scope) {
    if (!scopeError.value) return
    const recovered = captureRecentVisitsScope(currentIdentity())
    if (!recovered) return
    // 绑定记录恢复后仅按已确认的当前身份只读恢复，不读取事件中的其他账号 key。
    refreshReadOnly(recovered)
    return
  }
  // 检查身份漂移必须先于 key 过滤，避免其他账号的事件让旧列表继续可见。
  if (!isRecentVisitsScopeCurrent(scope, currentIdentity())) {
    clearScopeView(true)
    return
  }
  if (event.key !== null && event.key !== scope.key) return

  refreshReadOnly()
}

onMounted(load)
onMounted(loadSections)
// 未登录则跳转走
onMounted(() => {
  window.addEventListener('auth-state-changed', onAuthStateChanged)
  window.addEventListener('recent-visits-updated', onRecentUpdated)
  window.addEventListener('storage', onStorageChanged)
  if (!isLoggedIn.value) {
    router.replace({ name: 'discover' })
  }
})
watch(isLoggedIn, (v) => {
  if (!v) {
    clearScopeView(false)
    router.replace({ name: 'discover' })
  }
})
watch([() => authStore.token, () => authStore.user?.id ?? authStore.user?.userId], () => {
  query.value.page = 1
  inputPage.value = '1'
  if (isLoggedIn.value) load()
})
watch(() => query.value.page, (val) => {
  inputPage.value = String(val || 1)
}, { immediate: true })

onBeforeUnmount(() => {
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
  window.removeEventListener('recent-visits-updated', onRecentUpdated)
  window.removeEventListener('storage', onStorageChanged)
})
</script>

<template>
  <section class="ui-page recent-history">
    <h1 class="sr-only">浏览历史</h1>
    <section v-if="isLoggedIn" class="ui-panel overflow-hidden">
      <form class="ui-toolbar recent-history__toolbar" @submit.prevent="applySearch">
        <button type="button" class="ui-icon-button recent-history__back" @click="safeBack()" aria-label="返回上一页" title="返回上一页">
          <UiIcon name="back" />
        </button>
        <label class="recent-history__search">
          <span class="sr-only">搜索浏览记录</span>
          <UiIcon name="search" class="recent-history__search-icon" />
          <input v-model="searchText" class="ui-field" placeholder="搜索标题或路径" aria-label="搜索标题或路径" />
        </label>
        <button type="submit" class="ui-icon-button" aria-label="搜索浏览记录" title="搜索浏览记录"><UiIcon name="search" /><span class="sr-only">搜索</span></button>
        <label class="recent-history__section-filter">
          <span class="sr-only">按分区筛选</span>
          <select v-model="query.sectionId" class="ui-field" aria-label="按分区筛选" @change="query.page=1">
            <option value="">全部分区</option>
            <option v-for="s in sections" :key="s.id" :value="s.id">{{ s.name || ('#' + s.id) }}</option>
          </select>
        </label>
        <button type="button" class="ui-icon-button recent-history__clear text-[var(--ui-danger)] hover:bg-[var(--ui-danger-soft)]" aria-label="清空浏览记录" title="清空浏览记录" :disabled="!hasValidDisplayedScope" @click="clearAll">
          <UiIcon name="trash" class="recent-history__clear-icon" />
          <span class="sr-only">清空</span>
        </button>
      </form>

      <div v-if="scopeError" class="ui-empty" role="alert">
        <h2>账号状态已变化</h2>
        <p>浏览记录暂不可用，请重新加载。</p>
        <button type="button" class="ui-button" @click="load">重新加载</button>
      </div>

      <template v-else>
      <div>
        <div v-if="filteredItems.length === 0" class="ui-empty" role="status">
          <h2>暂无浏览记录</h2>
          <router-link v-if="!query.q" to="/discover" class="ui-button mt-3">发现帖子</router-link>
        </div>
        <ul v-else>
          <ThreadListRow v-for="v in pagedItems" :key="(v.id ?? v.path)" :to="v.path" :title="v.title || v.name || v.path"
            :excerpt="previews[visitThreadId(v)]?.excerpt" :image-url="previews[visitThreadId(v)]?.image">
            <template #meta>
              <span v-if="v.sectionName || v.sectionId" class="ui-tag">{{ v.sectionName || v.sectionId }}</span>
              <span>{{ formatRelative(v.ts) }}</span>
              <span v-if="formatVisitedAt(v.ts)" aria-hidden="true">·</span>
              <span>{{ formatVisitedAt(v.ts) }}</span>
            </template>
            <template #actions>
              <div class="ml-auto flex flex-wrap items-center gap-2">
                <router-link :to="v.path" class="ui-icon-button" aria-label="查看帖子" title="查看帖子"><UiIcon name="eye" /><span class="sr-only">查看</span></router-link>
                <button type="button" class="ui-icon-button text-[var(--ui-danger)] hover:bg-[var(--ui-danger-soft)]" :aria-label="`移除 ${v.title || v.name || v.path}`" :title="`移除 ${v.title || v.name || v.path}`" @click="removeOne(v)"><UiIcon name="trash" /><span class="sr-only">移除</span></button>
              </div>
            </template>
          </ThreadListRow>
        </ul>
      </div>

      <footer class="flex flex-col gap-3 border-t border-[var(--ui-border)] px-4 py-4 text-sm sm:flex-row sm:items-center sm:justify-between sm:px-6">
        <div class="text-xs text-[var(--ui-muted)]">共 {{ filteredItems.length }} 条 · 每页 {{ query.size }} 条</div>
        <div class="ui-pagination-controls">
          <button type="button" class="ui-icon-button" aria-label="上一页" title="上一页" :disabled="(query.page || 1) <= 1" @click="prevPage"><UiIcon name="previous" /><span class="sr-only">上一页</span></button>
          <label class="ui-page-position ui-muted text-sm">
            <span>第</span>
            <input v-model="inputPage" aria-label="页码" class="ui-field text-center" inputmode="numeric" @keyup.enter="goToInputPage" @blur="goToInputPage" />
            <span>/ {{ totalPages }} 页</span>
          </label>
          <button type="button" class="ui-icon-button" aria-label="下一页" title="下一页" :disabled="(query.page || 1) >= totalPages" @click="nextPage"><UiIcon name="next" /><span class="sr-only">下一页</span></button>
        </div>
      </footer>
      </template>
    </section>
  </section>
</template>

<style scoped>
.recent-history__toolbar { align-items: center; }
.recent-history__back { margin-inline-end: 2px; }
.recent-history__search { position: relative; display: flex; min-width: min(100%, 13rem); flex: 1; align-items: center; }
.recent-history__search .ui-field { padding-inline-start: 38px; }
.recent-history__search-icon { position: absolute; inset-inline-start: 12px; z-index: 1; width: 18px; height: 18px; color: var(--ui-muted); }
.recent-history__section-filter { flex: 0 1 12rem; min-width: 9rem; }
.recent-history__back svg { width: 18px; height: 18px; }
.recent-history__clear-icon { width: 17px; height: 17px; flex: none; }
@media (max-width: 640px) {
  .recent-history__toolbar { display: grid; grid-template-columns: auto minmax(0, 1fr) auto auto; }
  .recent-history__search { grid-column: 2; min-width: 0; }
  .recent-history__section-filter { grid-column: 1 / -1; width: 100%; min-width: 0; }
  .recent-history__toolbar > .recent-history__clear { grid-column: 4; grid-row: 1; }
  .recent-history__clear { min-width: 44px; }
}
</style>
