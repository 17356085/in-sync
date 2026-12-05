<template>
  <div ref="searchRoot" class="relative flex shrink-0 items-center lg:mx-4 lg:flex-1" @focusout="onSearchFocusOut">
    <button
      ref="searchTrigger"
      type="button"
      class="inline-flex h-12 w-12 shrink-0 items-center justify-center rounded p-1.5 text-[var(--ui-ink)] hover:bg-[var(--ui-subtle)] focus:outline-none focus:ring-2 focus:ring-[var(--ui-primary)] lg:hidden"
      aria-label="搜索"
      title="搜索"
      aria-controls="header-search-panel"
      :aria-expanded="mobileSearchOpen"
      @click="toggleMobileSearch"
    >
      <UiIcon name="search" />
    </button>

    <div
      id="header-search-panel"
      @keydown.esc="onPanelEscape"
      class="mobile-search-panel"
      :class="[
        mobileSearchOpen
          ? 'fixed inset-x-2 top-14 z-50 mt-2 block w-auto max-w-none rounded-lg border border-[var(--ui-border)] bg-[var(--ui-surface)] p-2 shadow-xl'
          : 'hidden',
        'lg:static lg:inset-x-auto lg:top-auto lg:mt-0 lg:block lg:w-auto lg:max-w-none lg:flex-1 lg:rounded-none lg:border-0 lg:bg-transparent lg:p-0 lg:shadow-none',
      ]"
    >
      <div class="flex flex-col gap-2 lg:flex-row lg:items-center lg:gap-3">
        <div class="inline-flex self-start rounded-lg border border-[var(--ui-border)] bg-[var(--ui-subtle)] p-0.5 lg:self-auto" role="group" aria-label="搜索范围">
          <button
            type="button"
            class="ui-icon-button"
            :class="searchType === 'threads' ? 'bg-[var(--ui-surface)] text-[var(--ui-accent)] shadow-sm font-medium' : 'ui-muted hover:text-[var(--ui-ink)]'"
            :aria-pressed="searchType === 'threads'"
            aria-label="搜帖子"
            title="搜帖子"
            @click="emit('update:search-type', 'threads')"
          ><UiIcon name="document" /></button>
          <button
            type="button"
            class="ui-icon-button"
            :class="searchType === 'users' ? 'bg-[var(--ui-surface)] text-[var(--ui-accent)] shadow-sm font-medium' : 'ui-muted hover:text-[var(--ui-ink)]'"
            :aria-pressed="searchType === 'users'"
            aria-label="搜用户"
            title="搜用户"
            @click="emit('update:search-type', 'users')"
          ><UiIcon name="users" /></button>
        </div>

        <div class="relative min-w-0 flex-1">
          <input
            ref="searchInput"
            :value="searchQuery"
            type="text" aria-label="搜索关键词"
            :placeholder="searchType === 'users' ? '搜索用户名/昵称' : '搜索帖子标题或内容'"
            class="ui-field min-h-12 pr-14 text-base"
            @input="onSearchInput"
            @keydown="onInputKeydown"
            @focus="onSearchFocus"
            @blur="emit('input-blur')"
          />
          <button
            type="button"
            class="absolute right-1 top-1/2 inline-flex h-11 w-11 -translate-y-1/2 items-center justify-center rounded bg-[var(--ui-primary)] p-2 text-white hover:bg-[var(--ui-primary-hover)] motion-safe:transition-colors"
            aria-label="搜索"
            title="搜索"
            @click="emitSearch"
          >
            <UiIcon name="search" />
            <span class="sr-only">搜索</span>
          </button>

          <div v-if="searchShortcutsVisible"
            class="absolute z-50 mt-2 w-full rounded-md border border-[var(--ui-border)] bg-[var(--ui-surface)] p-2 shadow-lg"
          >
            <div v-if="history?.length" class="flex items-center justify-between gap-2 px-2 py-1 text-xs">
              <span class="font-medium">搜索历史</span>
              <button type="button" class="ui-icon-button" aria-label="清除搜索历史" title="清除搜索历史" @click="emit('clear-history')"><UiIcon name="trash" /></button>
            </div>
            <ul v-if="history?.length" class="ui-scroll ui-scroll-on-interaction max-h-48 overflow-auto text-sm">
              <li v-for="entry in history" :key="entry.type + ':' + entry.query">
                <button type="button" class="flex w-full items-center gap-2 rounded px-2 py-2 text-left hover:bg-[var(--ui-subtle)]"
                  @click="useHistory(entry)">
                  <span class="ui-muted shrink-0 text-xs">{{ entry.type === 'users' ? '用户' : '帖子' }}</span>
                  <span class="truncate">{{ entry.query }}</span>
                </button>
              </li>
            </ul>
            <div v-if="popularSearches?.length" class="px-2 py-1 text-xs font-medium">热门搜索</div>
            <ul v-if="popularSearches?.length" class="flex flex-wrap gap-1 p-2 text-sm">
              <li v-for="query in popularSearches" :key="query">
                <button type="button" class="ui-tag" @click="useHistory({ type: searchType, query })">{{ query }}</button>
              </li>
            </ul>
          </div>

          <div
            v-if="searchType === 'users' && suggestOpen && String(searchQuery || '').trim()"
            class="absolute z-50 mt-2 w-full max-w-[calc(100vw-1rem)] rounded-md border border-[var(--ui-border)] bg-[var(--ui-surface)] shadow-lg"
          >
            <div v-if="suggestLoading" class="px-3 py-2 text-xs ui-muted">加载中...</div>
            <div v-else-if="suggestError" class="px-3 py-2 text-xs text-[var(--ui-danger)]">{{ suggestError }}</div>
          <ul v-else class="ui-scroll ui-scroll-on-interaction max-h-64 overflow-auto p-1 text-sm">
              <li v-if="!visibleSuggestions.length" class="px-3 py-2 text-xs ui-muted">无匹配</li>
              <li
                v-for="(u, idx) in visibleSuggestions.slice(0, 5)"
                :key="u.id"
                @mousemove="emit('update:active-index', idx)"
              >
                <router-link
                  :to="'/users/' + u.id"
                  class="flex items-center justify-between rounded px-3 py-2 hover:bg-[var(--ui-subtle)]"
                  :class="activeIndex === idx ? 'bg-[var(--ui-accent-soft)] text-[var(--ui-accent)]' : ''"
                  @click="emit('close-suggest')"
                >
                  <div class="flex min-w-0 items-center gap-2">
                    <template v-if="suggestProfiles[String(u.id)]?.avatarUrl">
                      <img :src="normalizeImageUrl(suggestProfiles[String(u.id)].avatarUrl)" alt="avatar" class="h-6 w-6 rounded-full border border-[var(--ui-border)] object-cover" />
                    </template>
                    <template v-else>
                      <div class="flex h-6 w-6 items-center justify-center rounded-full bg-[var(--ui-subtle)] text-[10px] font-medium">
                        {{ String((suggestProfiles[String(u.id)]?.nickname || u.username || 'U')).slice(0, 1).toUpperCase() }}
                      </div>
                    </template>
                    <div class="truncate">
                      <span class="font-medium" v-html="renderHighlightedTextHtml(suggestProfiles[String(u.id)]?.nickname || u.username, searchQuery)"></span>
                      <span v-if="suggestProfiles[String(u.id)]?.nickname" class="ml-2 text-xs ui-muted">{{ u.username }}</span>
                    </div>
                  </div>
                  <span class="text-xs ui-muted">#{{ u.id }}</span>
                </router-link>
              </li>
            </ul>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { normalizeImageUrl } from '@/utils/image'
import { highlightText } from '@/utils/text'
import type { SearchHistoryEntry, SearchType } from './searchHistory'
import type { User, UserProfile } from '@/types'

type SuggestProfile = Pick<UserProfile, 'avatarUrl' | 'nickname'>

const props = defineProps<{
  searchType: SearchType
  searchQuery: string
  suggestOpen: boolean
  suggestLoading: boolean
  suggestError: string
  visibleSuggestions: User[]
  suggestProfiles: Record<string, SuggestProfile>
  activeIndex: number
  history?: SearchHistoryEntry[]
  popularSearches?: string[]
}>()

const emit = defineEmits<{
  'update:search-type': [value: SearchType]
  'update:search-query': [value: string]
  'update:active-index': [value: number]
  search: []
  'use-history': [entry: SearchHistoryEntry]
  'clear-history': []
  'input-keydown': [event: KeyboardEvent]
  'input-focus': []
  'input-blur': []
  'close-suggest': []
}>()

const searchRoot = ref<HTMLElement | null>(null)
const searchTrigger = ref<HTMLButtonElement | null>(null)
const searchInput = ref<HTMLInputElement | null>(null)
const mobileSearchOpen = ref(false)
const historyOpen = ref(false)
const searchShortcutsVisible = computed(() => historyOpen.value && !props.searchQuery.trim()
  && Boolean(props.history?.length || props.popularSearches?.length))

function renderHighlightedTextHtml(text: string | null | undefined, keyword: string | null | undefined): string {
  return highlightText(text, keyword)
}

function toggleMobileSearch(): void {
  mobileSearchOpen.value = !mobileSearchOpen.value
  if (mobileSearchOpen.value) {
    void nextTick(() => searchInput.value?.focus())
  }
}

function closeMobileSearch(restoreFocus = false): void {
  mobileSearchOpen.value = false
  historyOpen.value = false
  if (restoreFocus) void nextTick(() => searchTrigger.value?.focus())
}

function onPanelEscape(event: KeyboardEvent): void {
  if (!mobileSearchOpen.value && !searchShortcutsVisible.value) return
  event.preventDefault()
  event.stopPropagation()
  closeMobileSearch(mobileSearchOpen.value)
}

function onSearchFocus(): void {
  historyOpen.value = true
  emit('input-focus')
}

function onSearchFocusOut(event: FocusEvent): void {
  if (!(event.relatedTarget instanceof Node) || !searchRoot.value?.contains(event.relatedTarget)) {
    historyOpen.value = false
  }
}

function useHistory(entry: SearchHistoryEntry): void {
  emit('use-history', entry)
  closeMobileSearch()
}

function emitSearch(): void {
  emit('search')
  closeMobileSearch()
}

function onSearchInput(event: Event): void {
  const target = event.target as HTMLInputElement | null
  emit('update:search-query', target?.value || '')
}

function onInputKeydown(event: KeyboardEvent): void {
  emit('input-keydown', event)
  if (event.key === 'Enter') {
    closeMobileSearch()
  }
}

function onDocumentPointerDown(event: PointerEvent): void {
  const target = event.target
  if (!(target instanceof Node)) return
  if (!searchRoot.value?.contains(target)) closeMobileSearch()
}

onMounted(() => document.addEventListener('pointerdown', onDocumentPointerDown))
onBeforeUnmount(() => document.removeEventListener('pointerdown', onDocumentPointerDown))
</script>

<style scoped>
.mobile-search-panel {
  top: calc(56px + env(safe-area-inset-top, 0px));
}

@media (min-width: 1024px) {
  .mobile-search-panel {
    top: auto;
  }
}
</style>
