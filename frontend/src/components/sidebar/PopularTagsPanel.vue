<template>
  <section v-if="showPanel" class="sidebar-section p-3" :aria-label="currentTagSectionName ? `${currentTagSectionName}热门标签` : tagPanelTitle">
    <div class="flex items-center justify-between gap-2">
      <UiIcon name="tag" class="ui-muted ml-1" />
      <button
        type="button"
        class="ui-icon-button"
        :aria-label="tagsExpanded ? '收起标签' : '更多标签'"
        :title="tagsExpanded ? '收起标签' : '更多标签'"
        :aria-expanded="tagsExpanded"
        @click="toggleTagsExpanded"
      >
        <UiIcon name="next" class="h-4 w-4 motion-safe:transition-transform" :class="tagsExpanded ? '-rotate-90' : 'rotate-90'" />
      </button>
    </div>
    <div v-if="tagsLoading" class="py-2 text-xs ui-muted">加载中...</div>
    <div v-else-if="tagsError" class="py-2 text-xs text-[var(--ui-danger)]">{{ tagsError }}</div>
    <div v-else-if="popularTags.length === 0" class="py-2 text-xs ui-muted">暂无标签</div>
    <div v-else class="flex flex-wrap gap-2">
      <router-link
        v-for="tag in popularTags"
        :key="tag.id"
        :to="tagLink(tag.name)"
        :title="`${tag.name} · ${tag.threadCount} 篇帖子`"
        class="ui-tag max-w-full gap-1"
      >
        <span class="truncate">#{{ tag.name }}</span>
        <span class="shrink-0 text-[10px]">{{ tag.threadCount }}</span>
      </router-link>
    </div>

    <div
      class="grid overflow-hidden motion-safe:transition-[grid-template-rows,opacity] motion-safe:duration-200"
      :inert="!tagsExpanded" :class="tagsExpanded ? 'mt-3 grid-rows-[1fr] opacity-100' : 'grid-rows-[0fr] opacity-0'"
    >
      <div class="min-h-0">
        <div class="rounded-lg border border-[var(--ui-border)] bg-[var(--ui-subtle)]/70 p-2.5">
          <input
            v-model="tagSearch"
            type="text"
            class="ui-field text-xs"
            aria-label="搜索标签"
            placeholder="搜索标签"
          />
          <div v-if="allTagsLoading" class="py-4 text-center text-xs ui-muted">加载中...</div>
          <div v-else-if="allTagsError" class="py-4 text-center text-xs text-[var(--ui-danger)]">{{ allTagsError }}</div>
          <div v-else-if="allTags.length === 0" class="py-4 text-center text-xs ui-muted">暂无匹配标签</div>
          <div v-else class="mt-2 flex flex-wrap gap-2">
            <router-link
              v-for="tag in allTags"
              :key="tag.id"
              :to="tagLink(tag.name)"
              :title="`${tag.name} · ${tag.threadCount} 篇帖子`"
              class="ui-tag max-w-full gap-1"
            >
              <span class="truncate">#{{ tag.name }}</span>
              <span class="shrink-0 text-[10px]">{{ tag.threadCount }}</span>
            </router-link>
          </div>
          <div v-if="!allTagsError && (!allTagsLoading || allTagsTotal > 0)" class="mt-3 flex flex-wrap items-center justify-between gap-2 text-xs ui-muted">
            <span class="whitespace-nowrap">共 {{ allTagsTotal }} 个标签</span>
            <nav v-if="allTagsTotalPages > 1" class="ui-pagination-controls" aria-label="标签分页">
              <button
                type="button"
                aria-label="上一页"
                title="上一页"
                class="ui-icon-button"
                :disabled="allTagsPage <= 1 || allTagsLoading"
                @click="setTagsPage(allTagsPage - 1)"
              >
                <UiIcon name="previous" />
              </button>
              <span class="ui-page-position" aria-live="polite">{{ allTagsPage }} / {{ allTagsTotalPages }}</span>
              <button
                type="button"
                aria-label="下一页"
                title="下一页"
                class="ui-icon-button"
                :disabled="allTagsPage >= allTagsTotalPages || allTagsLoading"
                @click="setTagsPage(allTagsPage + 1)"
              >
                <UiIcon name="next" />
              </button>
            </nav>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { listPopularTags, listTags } from '@/api/tags'
import { getSingleQueryValue } from '@/utils/router'
import type { Id, Section, TagStats } from '@/types'

const props = defineProps<{
  sections?: Section[]
  sectionName?: string
}>()

const route = useRoute()
const popularTags = ref<TagStats[]>([])
const tagsLoading = ref(false)
const tagsError = ref('')
let tagsRequestSeq = 0
const tagsExpanded = ref(false)
const tagSearch = ref('')
const allTags = ref<TagStats[]>([])
const allTagsLoading = ref(false)
const allTagsError = ref('')
const allTagsPage = ref(1)
const allTagsSize = 18
const allTagsTotal = ref(0)
let allTagsRequestSeq = 0
let tagSearchTimer: ReturnType<typeof setTimeout> | null = null
const showPanel = computed(() => tagsLoading.value || Boolean(tagsError.value) || popularTags.value.length > 0)

const currentTagSectionId = computed<Id | null>(() => {
  const raw = route.query.sectionId ? getSingleQueryValue(route.query.sectionId) : ''
  return raw || null
})

const currentTagSectionName = computed(() => {
  if (!currentTagSectionId.value) return ''
  return props.sectionName || props.sections?.find((section) => String(section.id) === String(currentTagSectionId.value))?.name || ''
})

const tagPanelTitle = computed(() => currentTagSectionId.value ? '分区热门标签' : '热门标签')
const allTagsTotalPages = computed(() => Math.max(1, Math.ceil(allTagsTotal.value / allTagsSize)))

function tagLink(name: string) {
  const query: Record<string, Id> = { tag: name, page: 1 }
  if (currentTagSectionId.value) query.sectionId = currentTagSectionId.value
  return { name: 'discover', query }
}

async function loadTagsData(): Promise<void> {
  const requestSeq = ++tagsRequestSeq
  tagsLoading.value = true
  tagsError.value = ''
  try {
    const items = await listPopularTags({ sectionId: currentTagSectionId.value, size: 12 })
    if (requestSeq === tagsRequestSeq) popularTags.value = items
  } catch (_) {
    if (requestSeq === tagsRequestSeq) {
      popularTags.value = []
      tagsError.value = '标签加载失败'
    }
  } finally {
    if (requestSeq === tagsRequestSeq) tagsLoading.value = false
  }
}

async function loadAllTagsData(): Promise<void> {
  const requestSeq = ++allTagsRequestSeq
  allTagsLoading.value = true
  allTagsError.value = ''
  try {
    const data = await listTags({
      q: tagSearch.value,
      sectionId: currentTagSectionId.value,
      page: allTagsPage.value,
      size: allTagsSize,
    })
    if (requestSeq === allTagsRequestSeq) {
      allTags.value = data.items
      allTagsTotal.value = data.total
    }
  } catch (_) {
    if (requestSeq === allTagsRequestSeq) {
      allTags.value = []
      allTagsTotal.value = 0
      allTagsError.value = '标签加载失败'
    }
  } finally {
    if (requestSeq === allTagsRequestSeq) allTagsLoading.value = false
  }
}

function toggleTagsExpanded(): void {
  tagsExpanded.value = !tagsExpanded.value
  if (tagsExpanded.value && allTags.value.length === 0 && !allTagsLoading.value) {
    allTagsPage.value = 1
    void loadAllTagsData()
  }
}

function setTagsPage(page: number): void {
  const next = Math.min(Math.max(1, page), allTagsTotalPages.value)
  if (next === allTagsPage.value) return
  allTagsPage.value = next
  void loadAllTagsData()
}

function onThreadTagsUpdated(): void {
  void loadTagsData()
  if (tagsExpanded.value) void loadAllTagsData()
}

onMounted(() => {
  void loadTagsData()
  window.addEventListener('thread-tags-updated', onThreadTagsUpdated)
})

watch(currentTagSectionId, () => {
  void loadTagsData()
  if (tagsExpanded.value) {
    allTagsPage.value = 1
    void loadAllTagsData()
  }
})

watch(tagSearch, () => {
  if (!tagsExpanded.value) return
  if (tagSearchTimer) clearTimeout(tagSearchTimer)
  tagSearchTimer = setTimeout(() => {
    allTagsPage.value = 1
    void loadAllTagsData()
  }, 250)
})

onBeforeUnmount(() => {
  tagsRequestSeq += 1
  allTagsRequestSeq += 1
  if (tagSearchTimer) clearTimeout(tagSearchTimer)
  window.removeEventListener('thread-tags-updated', onThreadTagsUpdated)
})
</script>
