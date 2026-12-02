<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listThreads } from '@/api/threads'
import { firstContentImage } from '@/utils/contentImage'
import { normalizeImageUrl } from '@/utils/image'
import { createBaseMarkdownRenderer, renderInlineMarkdown } from '@/utils/markdownBase'
import { getSingleQueryValue } from '@/utils/router'
import { getEmptyPageFallback } from '@/utils/pagination'
import { formatAbsoluteTime, formatRelativeTime } from '@/composables/time'
import DiscoverContext from '@/components/DiscoverContext.vue'
import BrandIllustration from '@/components/BrandIllustration.vue'
import ThreadListRow from '@/components/ThreadListRow.vue'
import UiIcon from '@/components/UiIcon.vue'
import type { Id, Thread } from '@/types'

const loading = ref(false)
const error = ref('')
const items = ref<Thread[]>([])
const page = ref(1)
const size = ref(10)
const total = ref(0)
const route = useRoute()
const router = useRouter()
const discoverFilterChips = ref<HTMLElement | null>(null)
const discoverActions = ref<HTMLElement | null>(null)
const sectionId = ref<Id | null>(null)
const currentSectionName = ref('')
const q = ref('')
const tag = ref('')
// 手动页码输入与校验
const inputPage = ref('')

const totalPages = computed(() => {
  const s = Number(size.value || 20)
  const t = Number(total.value || 0)
  return Math.max(1, Math.ceil(t / s))
})

function setPage(p: number) {
  const next = Math.min(Math.max(1, p), totalPages.value)
  const navigationSeq = ++pageNavigationSeq
  const routeSnapshot = captureRouteSnapshot()
  void (async () => {
    try {
      const navigationFailure = await router.push({
        name: 'discover',
        query: { ...route.query, page: next, sectionId: route.query.sectionId },
      })
      if (navigationSeq !== pageNavigationSeq || !isCurrentRouteSnapshot(routeSnapshot)) return
      if (navigationFailure) restoreInputToCurrentRoute()
    } catch (_) {
      if (navigationSeq !== pageNavigationSeq || !isCurrentRouteSnapshot(routeSnapshot)) return
      restoreInputToCurrentRoute()
    }
  })()
}

function prevPage() {
  setPage(Number(page.value) - 1)
}

function nextPage() {
  setPage(Number(page.value) + 1)
}

function goToInputPage() {
  const raw = String(inputPage.value || '').trim()
  if (!raw) {
    return
  }
  if (!/^\d+$/.test(raw)) {
    return
  }
  const n = Number(raw)
  if (!Number.isInteger(n)) {
    return
  }
  if (n < 1) {
    return
  }
  const target = Math.min(n, totalPages.value)
  setPage(target)
}

function sortThreadsByCreatedAt(list: Thread[]): Thread[] {
  return [...list].sort((a, b) => {
    const ta = a?.createdAt ? new Date(a.createdAt).getTime() : 0
    const tb = b?.createdAt ? new Date(b.createdAt).getTime() : 0
    const diff = tb - ta
    if (diff !== 0) return diff
    return Number(b?.id || 0) - Number(a?.id || 0)
  })
}

let loadRequestSeq = 0
let pageNavigationSeq = 0
// 仅保证页码落在后端 Java int 可解析范围内，不代表极大 offset 查询一定成功。
const JAVA_INT_MAX = 2_147_483_647

function normalizeRoutePage(raw: Parameters<typeof getSingleQueryValue>[0]): number {
  const value = raw ? Number(getSingleQueryValue(raw)) : 1
  return Number.isSafeInteger(value) && value >= 1 && value <= JAVA_INT_MAX ? value : 1
}

interface RouteSnapshot {
  page: string
  q: string
  tag: string
  sectionId: string
}

function captureRouteSnapshot(): RouteSnapshot {
  return {
    page: getSingleQueryValue(route.query.page),
    q: getSingleQueryValue(route.query.q),
    tag: getSingleQueryValue(route.query.tag),
    sectionId: getSingleQueryValue(route.query.sectionId),
  }
}

function isCurrentRouteSnapshot(snapshot: RouteSnapshot): boolean {
  const current = captureRouteSnapshot()
  return current.page === snapshot.page
    && current.q === snapshot.q
    && current.tag === snapshot.tag
    && current.sectionId === snapshot.sectionId
}

function restoreInputToCurrentRoute(): void {
  inputPage.value = String(normalizeRoutePage(route.query.page))
}

async function load() {
  const requestSeq = ++loadRequestSeq
  loading.value = true
  error.value = ''
  try {
    const routeSnapshot = captureRouteSnapshot()
    const sidRaw = routeSnapshot.sectionId
    const sid = sidRaw ? Number(sidRaw) : undefined
    const rp = normalizeRoutePage(routeSnapshot.page)
    const rq = routeSnapshot.q
    const rt = routeSnapshot.tag
    page.value = rp
    inputPage.value = String(page.value || '')
    if (sectionId.value !== (sid || null)) currentSectionName.value = ''
    sectionId.value = sid || null
    q.value = rq
    tag.value = rt
    const data = await listThreads({ q: rq, tag: rt, page: page.value, size: size.value, sectionId: sid })
    if (requestSeq !== loadRequestSeq || !isCurrentRouteSnapshot(routeSnapshot)) return

    const fallbackPage = getEmptyPageFallback(rp, data)
    if (fallbackPage !== null) {
      let navigationFailed = false
      try {
        const navigationFailure = await router.replace({
          name: 'discover',
          query: { ...route.query, page: fallbackPage },
        })
        navigationFailed = Boolean(navigationFailure)
      } catch (_) {
        navigationFailed = true
      }
      if (navigationFailed && requestSeq === loadRequestSeq && isCurrentRouteSnapshot(routeSnapshot)) {
        items.value = []
        currentSectionName.value = ''
        total.value = data.total
        size.value = data.size
        page.value = rp
        error.value = '无法返回有效页，请重试'
      }
      return
    }

    if (requestSeq !== loadRequestSeq || !isCurrentRouteSnapshot(routeSnapshot)) return
    items.value = sortThreadsByCreatedAt(data.items)
    currentSectionName.value = sid && data.items.length > 0 ? (data.items[0].sectionName || '') : ''
    total.value = data.total
    page.value = rp
    size.value = data.size
  } catch (_) {
    if (requestSeq === loadRequestSeq) error.value = '加载帖子失败'
  } finally {
    if (requestSeq === loadRequestSeq) loading.value = false
  }
}

function retryLoad(): void {
  void load()
}

onMounted(load)
watch(page, (val) => {
  inputPage.value = String(val || '')
})
watch(
  [
    () => route.query.q,
    () => route.query.page,
    () => route.query.tag,
    () => route.query.sectionId,
  ],
  () => {
    pageNavigationSeq += 1
    void load()
  },
)

// 提取纯文本摘要：移除图片、链接与 HTML 标签
function textExcerpt(mdText: string | undefined, maxLen = 180) {
  if (!mdText) return ''
  let s = String(mdText)
  // 移除 Markdown 代码块（```...``` 或 ~~~...~~~）与缩进代码块、行内代码
  s = s.replace(/```[\s\S]*?```/g, '')
  s = s.replace(/~~~[\s\S]*?~~~/g, '')
  s = s.replace(/^(?: {4}|\t).*$\n?/gm, '')
  s = s.replace(/`[^`]*`/g, '')
  // 移除 Markdown 图片
  s = s.replace(/!\[[^\]]*\]\([^)]+\)/g, '')
  // 将 Markdown 链接替换为可读文本
  s = s.replace(/\[([^\]]+)\]\(([^)]+)\)/g, '$1')
  // 摘要保持纯文本：去掉标题、引用、列表和强调标记，避免正文结构泄露到列表层级。
  s = s.replace(/^\s{0,3}(?:#{1,6}\s+|>\s?)/gm, '')
  s = s.replace(/^\s{0,3}(?:[-*+]\s+|\d+[.)]\s+)/gm, '')
  s = s.replace(/^\s{0,3}(?:-{3,}|_{3,}|\*{3,})\s*$/gm, '')
  s = s.replace(/(\*\*|__|~~)/g, '')
  s = s.replace(/(^|[\s([{])[*_](?=\S)/gm, '$1')
  s = s.replace(/[*_](?=$|[\s)\]}.,!?;:])/gm, '')
  // 移除 HTML 图片与标签
  s = s.replace(/<img[^>]*>/gi, '')
  s = s.replace(/<[^>]+>/g, '')
  // 折叠空白
  s = s.replace(/\s+/g, ' ').trim()
  if (s.length <= maxLen) return s
  return s.slice(0, maxLen) + '...'
}

// 预览图不再支持展开/收起，统一在固定最大尺寸内完整显示

// 标题行内 Markdown 渲染（仅文本行内，支持删除线），并进行清理
const mdTitle = createBaseMarkdownRenderer({ html: false, breaks: false })
mdTitle.renderer.rules.link_open = () => ''
mdTitle.renderer.rules.link_close = () => ''
function renderTitleMarkdownHtml(text: string | undefined) {
  return renderInlineMarkdown(mdTitle, text)
}

function getAuthorAvatarUrl(thread: Thread): string {
  return normalizeImageUrl(thread.authorAvatarUrl || '')
}

const threadPreviews = computed(() => items.value.map(thread => ({
  thread,
  excerpt: textExcerpt(thread.content || thread.contentMd),
  imageUrl: firstContentImage(thread.content || thread.contentMd) || firstContentImage(thread.contentHtml),
})))

const sectionFilterLabel = computed(() => currentSectionName.value || `分区 ${sectionId.value}`)
const discoverTitle = computed(() => {
  if (q.value) return '搜索帖子'
  if (sectionId.value !== null) return sectionFilterLabel.value
  if (tag.value) return `标签：${tag.value}`
  return '发现'
})
const hasActiveFilters = computed(() => Boolean(q.value || tag.value || sectionId.value !== null))

type DiscoverFilterKey = 'q' | 'tag' | 'sectionId'

function clearFilter(filter: DiscoverFilterKey): void {
  const query = { ...route.query }
  delete query[filter]
  query.page = '1'
  void router.push({ name: 'discover', query }).then((navigationFailure) => {
    if (navigationFailure) return
    void nextTick(() => {
      const nextChip = discoverFilterChips.value?.querySelector<HTMLElement>('.discover-filter-chip')
      const nextAction = discoverActions.value?.querySelector<HTMLElement>('a, button')
      const focusTarget = nextChip || nextAction
      focusTarget?.focus()
    })
  }).catch(() => undefined)
}
</script>

<template>
  <div class="ui-page discover-page discover-grid">
    <header class="discover-heading">
      <h1 class="sr-only">{{ discoverTitle }}</h1>
      <div class="discover-actions">
        <div v-if="hasActiveFilters" ref="discoverFilterChips" class="discover-filter-chips" role="group" aria-label="当前筛选">
          <button
            v-if="sectionId !== null"
            type="button"
            class="ui-tag discover-filter-chip"
            :aria-label="`清除分区筛选：${sectionFilterLabel}`"
            :title="`清除分区筛选：${sectionFilterLabel}`"
            @click="clearFilter('sectionId')"
          >
            <span class="discover-filter-chip__value"><UiIcon name="section" /><span>{{ sectionFilterLabel }}</span></span>
            <UiIcon name="close" class="discover-filter-chip__close" />
          </button>
          <button
            v-if="q"
            type="button"
            class="ui-tag discover-filter-chip"
            :aria-label="`清除搜索筛选：${q}`"
            :title="`清除搜索筛选：${q}`"
            @click="clearFilter('q')"
          >
            <span class="discover-filter-chip__value"><UiIcon name="search" /><span>{{ q }}</span></span>
            <UiIcon name="close" class="discover-filter-chip__close" />
          </button>
          <button
            v-if="tag"
            type="button"
            class="ui-tag discover-filter-chip"
            :aria-label="`清除标签筛选：${tag}`"
            :title="`清除标签筛选：${tag}`"
            @click="clearFilter('tag')"
          >
            <span class="discover-filter-chip__value"><span>#{{ tag }}</span></span>
            <UiIcon name="close" class="discover-filter-chip__close" />
          </button>
        </div>
        <nav ref="discoverActions" class="discovery-links" aria-label="发现快捷入口">
          <router-link to="/sections" class="ui-icon-button" aria-label="分区" title="分区"><UiIcon name="section" /></router-link>
          <router-link to="/ranking" class="ui-icon-button" aria-label="排行榜" title="排行榜"><UiIcon name="rank" /></router-link>
        </nav>
      </div>
    </header>
    <section class="discover-stream" aria-label="最新讨论">

      <div v-if="loading" class="ui-panel" role="status" aria-live="polite">
        <div class="ui-empty">
          <h2>正在加载...</h2>
          <div class="mx-auto mt-4 max-w-2xl space-y-3 text-left" aria-hidden="true">
            <div class="ui-skeleton h-5 w-2/3" />
            <div class="ui-skeleton h-4 w-full" />
            <div class="ui-skeleton h-4 w-5/6" />
          </div>
        </div>
      </div>
      <div v-else-if="error" class="ui-error" role="alert">
        <p>{{ error }}</p>
        <button type="button" class="ui-button mt-3" @click="retryLoad">重试</button>
      </div>
      <div v-else-if="items.length === 0" class="ui-panel ui-empty discover-empty">
        <div v-if="hasActiveFilters" class="ui-empty-scene">
          <div>
            <h2>暂无帖子</h2>
            <p>换一个筛选条件试试。</p>
          </div>
          <BrandIllustration name="search-empty" />
        </div>
        <template v-else>
          <BrandIllustration name="dialog" class="discussion-artwork" />
          <h2>暂无帖子</h2>
          <router-link to="/threads/new" class="ui-button mt-3">发第一篇帖子</router-link>
        </template>
      </div>
      <div v-else class="ui-panel discover-results overflow-hidden">
        <ul class="discover-results__list">
          <ThreadListRow v-for="{ thread: t, excerpt, imageUrl } in threadPreviews" :key="t.id"
            class="discover-thread" :to="`/threads/${t.id}`" :title="t.title" :excerpt="excerpt" :image-url="imageUrl">
                <template #title><span v-html="renderTitleMarkdownHtml(t.title)" /></template>
                <template v-if="t.tags?.length" #tags>
                    <router-link
                      v-for="tag in t.tags"
                      :key="tag"
                      :to="{ name: 'discover', query: { tag, page: 1, sectionId: t.sectionId } }"
                      class="ui-tag"
                    >
                      #{{ tag }}
                    </router-link>
                </template>
                <template #meta>
                  <router-link :to="t.authorId ? ('/users/' + t.authorId) : '/users'" class="inline-flex max-w-full min-w-0 items-center gap-2 text-[var(--ui-ink)] hover:text-[var(--ui-accent)]">
                    <img
                      :src="getAuthorAvatarUrl(t) || `https://api.dicebear.com/7.x/initials/svg?seed=${t.authorNickname || t.authorUsername || t.authorId || 'U'}`"
                      class="h-6 w-6 rounded-full bg-[var(--ui-subtle)] object-cover"
                      alt=""
                    />
                    <span class="truncate">{{ t.authorNickname || t.authorUsername || t.authorId }}</span>
                  </router-link>
                  <template v-if="sectionId === null && (t.sectionName || t.sectionId != null)">
                    <span aria-hidden="true">·</span>
                    <router-link :to="{ name: 'discover', query: { sectionId: t.sectionId, page: 1 } }" class="ui-tag">
                      {{ t.sectionName || t.sectionId }}
                    </router-link>
                    <span aria-hidden="true">·</span>
                  </template>
                  <time :datetime="t.createdAt" :title="formatAbsoluteTime(t.createdAt)">{{ formatRelativeTime(t.createdAt) || '时间未知' }}</time>
                  <span v-if="t.replyCount != null" class="discover-stat" :aria-label="t.replyCount + ' 条回复'">
                    <UiIcon name="reply" /> {{ t.replyCount }}
                  </span>
                  <span v-if="t.viewCount != null" class="discover-stat" :aria-label="t.viewCount + ' 次浏览'">
                    <UiIcon name="eye" /> {{ t.viewCount }}
                  </span>
                </template>
          </ThreadListRow>
        </ul>
        <div v-if="totalPages > 1" class="discover-results__pagination flex flex-wrap items-center justify-between gap-3 border-t border-[var(--ui-border)] px-4 py-4 sm:px-6">
          <div class="ui-muted text-xs">共 {{ total }} 条 · 每页 {{ size }} 条</div>
          <nav class="ui-pagination-controls" aria-label="帖子分页">
            <button class="ui-icon-button" aria-label="上一页" title="上一页" :disabled="page <= 1" @click="prevPage"><UiIcon name="previous" /><span class="sr-only">上一页</span></button>
            <span class="ui-page-position ui-muted text-sm lg:hidden" aria-live="polite">{{ page }} / {{ totalPages }}</span>
            <label class="ui-page-position ui-muted hidden text-sm lg:inline-flex">
              <span>第</span>
              <input
                v-model="inputPage"
                type="text"
                inputmode="numeric"
                pattern="[0-9]*"
                aria-label="页码"
                class="ui-field py-1 text-center"
                @keyup.enter="goToInputPage"
                @blur="goToInputPage"
              />
              <span>/ {{ totalPages }} 页</span>
            </label>
            <button class="ui-icon-button" aria-label="下一页" title="下一页" :disabled="page >= totalPages" @click="nextPage"><UiIcon name="next" /><span class="sr-only">下一页</span></button>
          </nav>
        </div>
      </div>
    </section>
    <DiscoverContext class="discover-sidebar" :section-id="sectionId" :current-section-name="currentSectionName" :searching="Boolean(q || tag)" />
  </div>
</template>

<style scoped>
.discover-heading { grid-area: controls; display: flex; justify-content: flex-end; align-items: center; min-height: 44px; margin-bottom: 8px; }
.discover-actions { display: flex; min-width: 0; max-width: 100%; align-items: center; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
.discovery-links { display: flex; flex: none; gap: 4px; }
.discover-filter-chips { display: flex; min-width: 0; max-width: 100%; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; }
.discover-filter-chip { min-width: 0; max-width: min(100%, 32rem); gap: 6px; min-height: 44px; border: 0; cursor: pointer; text-align: left; }
.discover-filter-chip__value { display: inline-flex; min-width: 0; align-items: center; gap: 5px; }
.discover-filter-chip__value > span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.discover-filter-chip__value svg, .discover-filter-chip__close { flex: none; width: 14px; height: 14px; }
.discover-filter-chip__close { color: currentColor; }
.discover-grid { display: grid; grid-template-areas: 'controls' 'stream' 'sidebar'; align-items: start; column-gap: 22px; }
.discover-stream { grid-area: stream; min-width: 0; }
.discover-stream:has(> .discover-empty) { align-self: stretch; display: grid; }
.discover-empty {
  display: grid;
  align-content: center;
  justify-items: center;
  min-block-size: max(19rem, calc(100svh - 12rem));
}
.discover-sidebar { grid-area: sidebar; margin-top: 22px; }
.discover-sidebar:not(:has(> *)) { display: none; }
.discover-thread time { cursor: default; }
.discover-stat { display: inline-flex; align-items: center; gap: 4px; }
.discover-stat svg { width: 15px; height: 15px; }
.discussion-artwork { max-width: 190px; margin: 0 auto 12px; }
@media (min-width: 1024px) {
  .discover-grid {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas: 'controls' 'stream';
  }
  /* The context component stays mounted while its optional panels resolve. Only an actual
     element child means there is sidebar content worth reserving a column for. */
  .discover-grid:not(:has(> .discover-sidebar > *)) {
    width: min(100%, 72rem);
    margin-inline: auto;
  }
  .discover-grid:not(:has(> .discover-sidebar > *)) { --thread-list-copy-width: 88ch; }
  .discover-grid:has(> .discover-sidebar > *) {
    grid-template-columns: minmax(0, 1fr) clamp(200px, 23%, 308px);
    grid-template-areas: 'controls .' 'stream sidebar';
  }
  .discover-sidebar { margin-top: 0; }
}
@media (max-width: 639px) {
  .discover-heading { margin-bottom: 4px; }
  .discover-actions { width: 100%; }
  .discover-filter-chips { flex: 1 1 0; justify-content: flex-end; }
  .discovery-links { margin-left: auto; }
  .discover-page h2 { overflow-wrap: anywhere; font-size: 17px; line-height: 1.5; }
}
</style>
