<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { listSections } from '@/api/sections'
import { listSectionPreviews } from '@/api/sectionPreviews'
import type { SectionPreviewItem } from '@/api/sectionPreviews'
import Pagination from '@/components/Pagination.vue'
import UiIcon from '@/components/UiIcon.vue'
import { sectionArtwork } from '@/config/sectionArtwork'
import { renderInlineMarkdown, createBaseMarkdownRenderer } from '@/utils/markdownBase'
import { normalizeImageUrl } from '@/utils/image'
import type { Section } from '@/types'

const SECTION_PAGE_SIZE = 20
const loading = ref(false)
const error = ref('')
const sections = ref<Section[]>([])
const page = ref(1)
const total = ref(0)
const readingSection = computed(() => sections.value.find(section => section.slug === 'literature')
  ?? sections.value.find(section => section.slug === 'reading'))
const readingEcho = ref(0)
const previews = ref<Record<string, SectionPreviewItem[]>>({})
const totals = ref<Record<string, number>>({})
const previewErrors = ref<Record<string, string>>({})
const previewLoading = ref<Record<string, boolean>>({})
const previewRequestSequence = new Map<string, number>()
let loadRequestSequence = 0
let disposed = false
const titleRenderer = createBaseMarkdownRenderer({ html: false, breaks: false })

function totalPageCount(rawTotal: unknown): number {
  const numericTotal = Number(rawTotal)
  if (!Number.isFinite(numericTotal) || numericTotal <= 0) return 1
  return Math.max(1, Math.ceil(numericTotal / SECTION_PAGE_SIZE))
}

const totalPages = computed(() => totalPageCount(total.value))
function sectionKey(section: Section): string {
  return String(section.id).replace(/^0+/, '') || '0'
}

function sectionLink(section: Section) {
  return { name: 'discover', query: { sectionId: section.id, page: 1 } }
}

function renderTitle(text: string | undefined): string {
  return renderInlineMarkdown(titleRenderer, text)
}

function formatTime(raw: string | undefined): string {
  if (!raw) return ''
  const time = new Date(raw)
  if (Number.isNaN(time.getTime())) return ''
  return time.toLocaleDateString()
}

function previewImageUrl(item: SectionPreviewItem): string {
  return normalizeImageUrl(item.coverUrl)
}

function isCurrentLoad(requestId: number): boolean {
  return !disposed && requestId === loadRequestSequence
}

async function loadPreview(section: Section, loadRequestId: number): Promise<void> {
  if (!isCurrentLoad(loadRequestId)) return
  const key = sectionKey(section)
  if (previewLoading.value[key]) return
  const requestId = (previewRequestSequence.get(key) || 0) + 1
  previewRequestSequence.set(key, requestId)
  previewLoading.value[key] = true
  previewErrors.value[key] = ''
  try {
    const data = await listSectionPreviews([section.id])
    if (!isCurrentLoad(loadRequestId) || previewRequestSequence.get(key) !== requestId) return
    const preview = data[0]
    if (!preview) throw new Error('分区预览响应缺少目标分区')
    previews.value[key] = preview.items
    totals.value[key] = preview.total
  } catch (_) {
    if (!isCurrentLoad(loadRequestId) || previewRequestSequence.get(key) !== requestId) return
    delete previews.value[key]
    delete totals.value[key]
    previewErrors.value[key] = '该分区帖子加载失败'
  } finally {
    if (isCurrentLoad(loadRequestId) && previewRequestSequence.get(key) === requestId) {
      previewLoading.value[key] = false
    }
  }
}

function retryPreview(section: Section): void {
  if (previewLoading.value[sectionKey(section)]) return
  void loadPreview(section, loadRequestSequence)
}

async function loadPreviews(sectionsToLoad: Section[], loadRequestId: number): Promise<void> {
  if (!isCurrentLoad(loadRequestId) || sectionsToLoad.length === 0) return

  const batchRequestIds = new Map<string, number>()
  sectionsToLoad.forEach((section) => {
    const key = sectionKey(section)
    const requestId = (previewRequestSequence.get(key) || 0) + 1
    previewRequestSequence.set(key, requestId)
    batchRequestIds.set(key, requestId)
    previewLoading.value[key] = true
    previewErrors.value[key] = ''
  })

  try {
    const data = await listSectionPreviews(sectionsToLoad.map((section) => section.id))
    if (!isCurrentLoad(loadRequestId)) return
    data.forEach((preview) => {
      const key = String(preview.sectionId)
      if (previewRequestSequence.get(key) !== batchRequestIds.get(key)) return
      previews.value[key] = preview.items
      totals.value[key] = preview.total
      previewLoading.value[key] = false
    })
  } catch (_) {
    if (!isCurrentLoad(loadRequestId)) return
    batchRequestIds.forEach((requestId, key) => {
      if (previewRequestSequence.get(key) !== requestId) return
      delete previews.value[key]
      delete totals.value[key]
      previewErrors.value[key] = '该分区帖子加载失败'
      previewLoading.value[key] = false
    })
  }
}

async function load(nextPage = page.value): Promise<void> {
  if (disposed) return
  const requestId = ++loadRequestSequence
  page.value = nextPage
  loading.value = true
  error.value = ''
  sections.value = []
  previews.value = {}
  totals.value = {}
  previewErrors.value = {}
  previewLoading.value = {}
  previewRequestSequence.clear()
  try {
    const data = await listSections({ page: nextPage, size: SECTION_PAGE_SIZE })
    if (!isCurrentLoad(requestId)) return
    const responseTotalPages = totalPageCount(data.total)
    if (data.items.length === 0 && nextPage > responseTotalPages) {
      return load(responseTotalPages)
    }
    sections.value = data.items
    page.value = data.page
    total.value = data.total
    void loadPreviews(data.items, requestId)
  } catch (_) {
    if (isCurrentLoad(requestId)) error.value = '加载分区失败'
  } finally {
    if (isCurrentLoad(requestId)) loading.value = false
  }
}

function setPage(nextPage: number): void {
  if (disposed || loading.value || !Number.isSafeInteger(nextPage) || nextPage <= 0) return
  const targetPage = Math.min(Math.max(1, nextPage), totalPages.value)
  if (targetPage === page.value) return
  void load(targetPage)
}

onMounted(load)
onUnmounted(() => {
  disposed = true
  loadRequestSequence += 1
  previewRequestSequence.clear()
})
</script>

<template>
  <section class="ui-page">
    <h1 class="ui-title sr-only">分区</h1>

    <div v-if="loading" class="ui-panel ui-empty" role="status">正在加载...</div>
    <div v-else-if="error" class="ui-error" role="alert">
      <p>{{ error }}</p>
      <button type="button" class="ui-button mt-3" @click="load()">重试</button>
    </div>
    <div v-else-if="sections.length === 0" class="ui-panel ui-empty" role="status">
      <h2>暂无分区</h2>
    </div>

    <ul v-else-if="sections.length" class="ui-panel overflow-hidden">
      <li
        v-for="section in sections"
        :key="section.id"
        class="ui-list-row"
      >
        <div class="grid gap-4 md:grid-cols-[220px_minmax(0,1fr)] xl:grid-cols-[260px_minmax(0,1fr)]">
          <div class="min-w-0 md:pr-1">
            <div class="flex items-center gap-3">
              <button v-if="section.id === readingSection?.id" type="button" class="ui-icon-button section-book" aria-label="让书页发出一段声波" title="让书页发出一段声波" @click="readingEcho++">
                <UiIcon name="book" />
                <UiIcon v-if="readingEcho" :key="readingEcho" name="activity" class="section-echo" />
              </button>
              <img v-else-if="sectionArtwork(section.slug)" class="section-index-art" :src="sectionArtwork(section.slug)" alt="" width="44" height="36" loading="lazy" decoding="async" />
              <span v-else class="inline-grid h-9 w-9 shrink-0 place-items-center rounded-lg bg-[var(--ui-accent-soft)] text-[var(--ui-accent)]"><UiIcon name="section" /></span>
              <span v-if="section.id === readingSection?.id" class="sr-only" role="status">{{ readingEcho ? '书页回应了' : '' }}</span>
              <router-link :to="sectionLink(section)" class="truncate text-lg font-bold text-[var(--ui-ink)] hover:text-[var(--ui-accent)]">
                {{ section.name }}
              </router-link>
            </div>
            <p v-if="section.description" class="mt-2 line-clamp-2 text-sm leading-6 text-[var(--ui-muted)]">
              {{ section.description }}
            </p>
            <div class="mt-3 flex flex-wrap items-center gap-2 text-xs text-[var(--ui-muted)]">
              <span v-if="previewLoading[sectionKey(section)]">帖子数加载中...</span>
              <span v-else-if="previewErrors[sectionKey(section)]">帖子数暂不可用</span>
              <span v-else-if="totals[sectionKey(section)] !== undefined" class="inline-flex items-center gap-1" :title="`${totals[sectionKey(section)]} 篇帖子`">
                <UiIcon name="document" class="h-3.5 w-3.5" />
                <span class="sr-only">帖子数 </span>{{ totals[sectionKey(section)] }} 篇帖子
              </span>
            </div>
          </div>

          <div class="min-w-0 px-1 py-1 md:border-l md:border-[var(--ui-border)] md:pl-4">
            <div v-if="previewLoading[sectionKey(section)]" class="border-t border-dashed border-[var(--ui-border)] px-2 py-5 text-center text-sm text-[var(--ui-muted)]" role="status">
              正在加载帖子...
            </div>
            <div v-else-if="previewErrors[sectionKey(section)]" class="ui-error mt-2" role="alert">
              <p>{{ previewErrors[sectionKey(section)] }}</p>
              <button type="button" class="ui-button mt-3" @click="retryPreview(section)">重试</button>
            </div>
            <ul v-else-if="(previews[sectionKey(section)] || []).length" class="grid divide-y divide-[var(--ui-border)] sm:grid-cols-2 sm:divide-x sm:divide-y-0">
              <li
                v-for="thread in previews[sectionKey(section)]"
                :key="thread.id"
                class="min-w-0"
              >
                <router-link
                  :to="`/threads/${thread.id}`"
                  class="group flex min-w-0 items-center gap-3 px-2 py-3 hover:bg-[var(--ui-subtle)] sm:px-3 sm:py-2"
                >
                  <div
                    v-if="previewImageUrl(thread)"
                    class="relative h-11 w-14 shrink-0 overflow-hidden rounded border border-[var(--ui-border)] bg-[var(--ui-subtle)]"
                  >
                    <img :src="previewImageUrl(thread)" alt="封面" loading="lazy" class="h-full w-full object-cover" />
                  </div>
                  <div class="min-w-0 flex-1">
                    <div class="block truncate text-sm font-medium leading-5 text-[var(--ui-ink)] group-hover:text-[var(--ui-accent)]" v-html="renderTitle(thread.title)" />
                    <div class="mt-0.5 flex items-center gap-2 text-xs leading-4 text-[var(--ui-muted)]">
                      <span class="truncate">{{ thread.authorNickname || thread.authorUsername || thread.authorId || '匿名用户' }}</span>
                      <span v-if="formatTime(thread.createdAt)">·</span>
                      <span>{{ formatTime(thread.createdAt) }}</span>
                    </div>
                  </div>
                </router-link>
              </li>
            </ul>
            <div v-else class="flex items-center justify-center border-t border-dashed border-[var(--ui-border)] px-2 py-5 text-sm text-[var(--ui-muted)]" role="status" title="暂无帖子">
              <UiIcon name="document" class="h-4 w-4" />
              <span class="sr-only">暂无帖子</span>
            </div>
          </div>
        </div>
      </li>
    </ul>

    <div v-if="!loading && !error && (sections.length > 0 || page > 1)" class="mt-6">
      <Pagination :page="page" :size="SECTION_PAGE_SIZE" :total="total" @update:page="setPage" />
    </div>
  </section>
</template>

<style scoped>
.section-index-art { flex: none; object-fit: contain; }
.dark .section-index-art { opacity: .82; }
@media (forced-colors: active) { .section-index-art { display: none; } }
.section-book { position: relative; flex: none; color: var(--ui-accent); }
.section-book .section-echo { display: none; }
@media (prefers-reduced-motion: no-preference) {
  .section-book .section-echo {
    position: absolute;
    inset: 0 0 auto auto;
    display: block;
    width: 14px;
    height: 14px;
    animation: section-echo 450ms ease-out forwards;
  }
}
@keyframes section-echo {
  from { opacity: 1; transform: translateY(2px); }
  to { opacity: 0; transform: translateY(-10px); }
}
</style>
