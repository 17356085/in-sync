<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listThreads } from '@/api/threads'
import { normalizeImageUrl } from '@/utils/image'
import { createBaseMarkdownRenderer, renderInlineMarkdown } from '@/utils/markdownBase'
import { getSingleQueryValue } from '@/utils/router'
import { getEmptyPageFallback } from '@/utils/pagination'
import { formatAbsoluteTime, formatRelativeTime } from '@/composables/time'
import DiscoverContext from '@/components/DiscoverContext.vue'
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

function firstImageUrl(mdText: string | undefined): string | undefined {
  if (!mdText) return undefined
  const text = String(mdText)
  // Markdown 图片语法 ![alt](url "title")
  const m1 = text.match(/!\[[^\]]*\]\(([^)\s]+)(?:\s+"[^"]*")?\)/)
  if (m1 && m1[1]) return normalizeImageUrl(m1[1])
  // HTML <img src="url">
  const m2 = text.match(/<img[^>]+src=["']([^"']+)["']/i)
  if (m2 && m2[1]) return normalizeImageUrl(m2[1])
  return undefined
}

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
function renderTitleMarkdownHtml(text: string | undefined) {
  return renderInlineMarkdown(mdTitle, text)
}

function getAuthorAvatarUrl(thread: Thread): string {
  return normalizeImageUrl(thread.authorAvatarUrl || '')
}
</script>

<template>
  <div class="ui-page discover-page">
    <header class="discover-heading">
      <div>
        <h1 class="ui-title">{{ q ? '搜索帖子' : currentSectionName || '发现' }}</h1>
        <p v-if="!q && !tag" class="ui-description">{{ currentSectionName ? '这个分区的最新讨论' : '社区最新讨论' }}</p>
      </div>
      <nav class="flex items-center gap-3 text-sm" aria-label="发现快捷入口">
        <router-link to="/sections" class="discovery-link"><UiIcon name="section" /> 分区</router-link>
        <router-link to="/ranking" class="discovery-link"><UiIcon name="rank" /> 排行榜</router-link>
      </nav>
    </header>
    <div class="discover-grid">
      <section class="discover-stream" aria-label="最新讨论">

        <div v-if="q || tag || (sectionId !== null && currentSectionName)" class="ui-toolbar mb-4 rounded-xl border border-[var(--ui-border)] bg-[var(--ui-surface)]" aria-label="当前筛选">
          <span class="ui-muted text-sm font-medium">当前筛选</span>
          <span v-if="sectionId !== null && currentSectionName" class="ui-tag">分区：{{ currentSectionName }}</span>
          <span v-if="q" class="ui-tag">搜索关键字：{{ q }}</span>
          <span v-if="tag" class="ui-tag">标签：#{{ tag }}</span>
          <router-link to="/discover" class="ui-icon-button ml-auto" aria-label="清除筛选" title="清除筛选"><UiIcon name="close" /></router-link>
        </div>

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
        <div v-else-if="items.length === 0" class="ui-panel ui-empty">
          <div class="discussion-mark" aria-hidden="true"><UiIcon name="activity" /></div>
          <h2>暂无帖子</h2>
          <p v-if="q || tag">换一个关键词或标签试试。</p>
          <router-link v-else to="/threads/new" class="ui-button mt-3">发第一篇帖子</router-link>
        </div>
        <div v-else class="ui-panel discover-results overflow-hidden">
          <ul class="discover-results__list">
            <li v-for="t in items" :key="t.id" class="ui-list-row discover-thread">
              <div class="discover-thread__layout flex min-w-0 flex-col items-start lg:flex-row">
                <div class="discover-thread__body w-full min-w-0 flex-1">
                  <div class="discover-thread__copy">
                    <router-link :to="`/threads/${t.id}`" class="group block">
                      <h2 class="mb-2 line-clamp-2 break-words text-lg font-semibold leading-snug text-[var(--ui-ink)] group-hover:text-[var(--ui-accent)]" v-html="renderTitleMarkdownHtml(t.title)" />
                    </router-link>
                    <p class="discover-thread__excerpt line-clamp-2 text-[var(--ui-muted)]">{{ textExcerpt(t.content) }}</p>
                    <div v-if="t.tags?.length" class="mt-3 flex flex-wrap gap-2">
                      <router-link
                        v-for="tag in t.tags"
                        :key="tag"
                        :to="{ name: 'discover', query: { tag, page: 1, sectionId: t.sectionId } }"
                        class="ui-tag"
                      >
                        #{{ tag }}
                      </router-link>
                    </div>
                  </div>

                  <div class="discover-thread__meta mt-4 flex min-w-0 flex-wrap items-center gap-x-3 gap-y-2 text-xs text-[var(--ui-muted)]">
                    <router-link :to="t.authorId ? ('/users/' + t.authorId) : '/users'" class="inline-flex max-w-full min-w-0 items-center gap-2 text-[var(--ui-ink)] hover:text-[var(--ui-accent)]">
                      <img
                        :src="getAuthorAvatarUrl(t) || `https://api.dicebear.com/7.x/initials/svg?seed=${t.authorNickname || t.authorUsername || t.authorId || 'U'}`"
                        class="h-6 w-6 rounded-full bg-[var(--ui-subtle)] object-cover"
                        alt=""
                      />
                      <span class="truncate">{{ t.authorNickname || t.authorUsername || t.authorId }}</span>
                    </router-link>
                    <span aria-hidden="true">·</span>
                    <router-link :to="{ name: 'discover', query: { sectionId: t.sectionId, page: 1 } }" class="ui-tag">
                      {{ t.sectionName || t.sectionId }}
                    </router-link>
                    <span aria-hidden="true">·</span>
                    <time :datetime="t.createdAt" :title="formatAbsoluteTime(t.createdAt)">{{ formatRelativeTime(t.createdAt) || '时间未知' }}</time>
                    <span v-if="t.replyCount != null" class="discover-stat" :aria-label="t.replyCount + ' 条回复'">
                      <UiIcon name="reply" /> {{ t.replyCount }}
                    </span>
                    <span v-if="t.viewCount != null" class="discover-stat" :aria-label="t.viewCount + ' 次浏览'">
                      <UiIcon name="eye" /> {{ t.viewCount }}
                    </span>
                  </div>
                </div>
                <router-link v-if="firstImageUrl(t.content)" :to="`/threads/${t.id}`" aria-label="查看帖子图片" class="discover-thread__media">
                  <img :src="firstImageUrl(t.content)" alt="" loading="lazy" class="h-full w-full object-cover" />
                </router-link>
              </div>
            </li>
          </ul>
          <div class="discover-results__pagination flex flex-wrap items-center justify-between gap-3 border-t border-[var(--ui-border)] px-4 py-4 sm:px-6">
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
      <DiscoverContext :section-id="sectionId" :current-section-name="currentSectionName" />
    </div>
  </div>
</template>

<style scoped>
.discover-heading { display: flex; justify-content: space-between; align-items: end; flex-wrap: wrap; gap: 14px; margin-bottom: 18px; }
.discover-heading .ui-title { font-size: 1.75rem; }
.discovery-link { display: inline-flex; min-height: 44px; align-items: center; gap: 6px; color: var(--ui-muted); }
.discovery-link svg { width: 17px; height: 17px; }
.discovery-link:hover { color: var(--ui-accent); }
.discover-grid { display: grid; align-items: start; gap: 22px; }
.discover-stream { min-width: 0; }
.discover-thread { padding: 16px 20px; }
.discover-thread__layout { gap: 12px 20px; }
.discover-thread__copy { max-width: 72ch; }
.discover-thread__excerpt { font-size: .875rem; line-height: 1.65; }
.discover-thread__meta { margin-top: 10px; }
.discover-thread__meta time { cursor: default; }
.discover-thread__media { flex: none; width: 100%; height: 144px; overflow: hidden; border-radius: 7px; border: 1px solid var(--ui-border); }
.discover-stat { display: inline-flex; align-items: center; gap: 4px; }
.discover-stat svg { width: 15px; height: 15px; }
.discussion-mark { display: grid; width: 54px; height: 48px; place-items: center; margin: 0 auto 14px; border: 1px solid var(--ui-border); border-radius: 10px 10px 10px 3px; background: var(--ui-accent-soft); color: var(--ui-accent); }
.discussion-mark svg { width: 31px; height: 31px; }
@media (min-width: 1024px) {
  .discover-grid { grid-template-columns: minmax(0, 1fr) clamp(200px, 23%, 308px); }
  .discover-thread__media { width: clamp(88px, 9vw, 148px); height: 100px; }
}
@media (max-width: 639px) {
  .discover-heading { gap: 4px; }
  .discover-heading .ui-title { font-size: 1.375rem; }
  .discover-thread { padding-inline: 15px; }
  .discover-page h2 { overflow-wrap: anywhere; font-size: 17px; line-height: 1.5; }
}
</style>
