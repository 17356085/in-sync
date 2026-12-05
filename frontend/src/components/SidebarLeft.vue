<template>
  <aside class="community-sidebar space-y-2" aria-label="社区导航">
    <!-- 主导航菜单 -->
    <nav class="sidebar-section" aria-label="浏览">
      <ul class="space-y-1 px-2 pb-2">
        <!-- 分区（可折叠） -->
        <li>
          <button
            @click="toggleSections" :aria-expanded="sectionsOpen" aria-controls="sidebar-sections"
            class="group flex w-full items-center justify-between rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isSectionsActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <div class="flex items-center gap-3">
              <UiIcon name="section" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
              <span>分区</span>
            </div>
            <UiIcon name="chevronRight" class="h-4 w-4 ui-muted transition-transform duration-200" :class="{ 'rotate-90': sectionsOpen }" />
          </button>
          
          <!-- 子菜单：分区列表 -->
          <div
            class="grid overflow-hidden motion-safe:transition-[grid-template-rows,opacity] motion-safe:duration-200"
            id="sidebar-sections" :inert="!sectionsOpen" :class="sectionsOpen ? 'grid-rows-[1fr] opacity-100' : 'grid-rows-[0fr] opacity-0'"
          >
            <div class="min-h-0 space-y-0.5 pl-10 pr-2 pt-1">
              <router-link
                to="/sections"
                class="block rounded-md px-2 py-1.5 text-xs transition-colors hover:bg-[var(--ui-subtle)] hover:text-[var(--ui-ink)]"
                :class="route.path === '/sections' ? 'bg-[var(--ui-accent-soft)] text-[var(--ui-accent)] font-medium' : 'ui-muted'"
              >
                全部分区
              </router-link>
              <div v-if="loadingSections" class="px-2 py-1 text-xs ui-muted">加载中...</div>
              <router-link
                v-else
                v-for="s in sections"
                :key="s.id"
                :to="{ name: 'discover', query: { sectionId: s.id } }"
                class="block truncate rounded-md px-2 py-1.5 text-xs transition-colors hover:bg-[var(--ui-subtle)] hover:text-[var(--ui-ink)]"
                :class="(route.name === 'discover' && String(route.query.sectionId) === String(s.id)) ? 'bg-[var(--ui-accent-soft)] text-[var(--ui-accent)] font-medium' : 'ui-muted'"
              >
                {{ s.name }}
              </router-link>
            </div>
          </div>
        </li>

        <!-- 发现 -->
        <li>
          <router-link
            to="/discover"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isDiscoverActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="discover" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>发现</span>
          </router-link>
        </li>

        <!-- 排行榜 -->
        <li>
          <router-link
            to="/ranking"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isRankingActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="rank" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>排行榜</span>
          </router-link>
        </li>
      </ul>
    </nav>

    <!-- 个人中心菜单 (仅登录) -->
    <nav v-if="isLoggedIn" class="sidebar-section" aria-label="个人导航">
      <ul class="space-y-1 px-2 pb-2">
        <li>
          <router-link to="/feed" class="sidebar-task">
            <UiIcon name="activity" />
            <span>关注动态</span>
          </router-link>
        </li>
        <li>
          <router-link
            to="/messages"
            class="flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium hover:bg-[var(--ui-subtle)]"
            active-class="text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]"
          >
            <UiIcon name="message" class="h-5 w-5 opacity-70" />
            <span>消息</span>
          </router-link>
        </li>
        <li>
          <router-link
            to="/my/threads"
            aria-label="我的帖子"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isMyThreadsActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="document" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>帖子</span>
          </router-link>
        </li>
        <li>
          <router-link
            to="/my/posts"
            aria-label="我的评论"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isMyPostsActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="comment" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>评论</span>
          </router-link>
        </li>
        <li>
          <router-link
            to="/my/bookmarks"
            aria-label="我的收藏"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isMyBookmarksActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="bookmark" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>收藏</span>
          </router-link>
        </li>
        <li>
          <router-link
            to="/my/reports"
            aria-label="我的举报"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isMyReportsActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="report" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>举报</span>
          </router-link>
        </li>
        <li>
          <router-link
            to="/settings"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isSettingsActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="settings" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>设置</span>
          </router-link>
        </li>
        <li>
          <router-link to="/history" class="sidebar-task">
            <UiIcon name="history" />
            <span>最近浏览</span>
          </router-link>
        </li>
        <li v-if="canReviewReports">
          <router-link
            to="/admin/reports"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isAdminReportsActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="shield" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>举报审核</span>
          </router-link>
        </li>
        <li v-if="isAdmin">
          <router-link
            to="/admin/community"
            class="group flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-200 hover:bg-[var(--ui-subtle)]"
            :class="isAdminCommunityActive ? 'text-[var(--ui-accent)] bg-[var(--ui-accent-soft)]' : 'text-[var(--ui-ink)]'"
          >
            <UiIcon name="building" class="h-5 w-5 opacity-70 group-hover:opacity-100" />
            <span>社区管理</span>
          </router-link>
        </li>
      </ul>
    </nav>
  </aside>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { storeToRefs } from 'pinia'
import { listSections } from '@/api/sections'
import { getGovernanceMe, type GovernanceMe } from '@/api/governance'
import { getStoredAccessToken } from '@/utils/authStorage'
import UiIcon from '@/components/UiIcon.vue'
import { homeOverviewEnabled } from '@/api/homeOverview'
import type { Section } from '@/types'

const route = useRoute()
const authStore = useAuthStore()
const { isLoggedIn } = storeToRefs(authStore)
const isSectionsActive = computed(() => route.name === 'sections' || route.path === '/sections')
const isDiscoverActive = computed(() => route.name === 'discover' || route.path === '/discover')
const isRankingActive = computed(() => route.name === 'ranking' || route.path === '/ranking')
const isSettingsActive = computed(() => route.path.startsWith('/settings'))
const isMyThreadsActive = computed(() => route.name === 'my-threads' || route.path === '/my/threads')
const isMyPostsActive = computed(() => route.name === 'my-posts' || route.path === '/my/posts')
const isMyBookmarksActive = computed(() => route.name === 'my-bookmarks' || route.path === '/my/bookmarks')
const isMyReportsActive = computed(() => route.name === 'my-reports' || route.path === '/my/reports')
const isAdminReportsActive = computed(() => route.name === 'admin-reports' || route.path === '/admin/reports')
const isAdminCommunityActive = computed(() => route.name === 'admin-community' || route.path === '/admin/community')
const governanceAccess = ref<GovernanceMe | null>(null)
const isAdmin = computed(() => governanceAccess.value?.admin === true)
const canReviewReports = computed(() => isAdmin.value || (governanceAccess.value?.moderatedSectionIds.length || 0) > 0)
let adminRequestSeq = 0

async function loadGovernanceVisibility(): Promise<void> {
  const requestSeq = ++adminRequestSeq
  if (!isLoggedIn.value) {
    governanceAccess.value = null
    return
  }

  const token = getStoredAccessToken()
  const generation = authStore.getAuthGeneration()

  try {
    const access = await getGovernanceMe()
    if (requestSeq === adminRequestSeq && isLoggedIn.value && getStoredAccessToken() === token && authStore.isAuthGenerationCurrent(generation)) {
      governanceAccess.value = access
    }
  } catch (_) {
    if (requestSeq === adminRequestSeq) {
      governanceAccess.value = null
    }
  }
}

// 分区折叠逻辑
const sectionsOpen = ref(Boolean(route.query.sectionId) || route.path === '/sections')
const sections = ref<Section[]>([])
const loadingSections = ref(false)
let sectionsRequestSeq = 0

async function loadSectionsData(): Promise<void> {
  if (sections.value.length > 0) return
  const requestSeq = ++sectionsRequestSeq
  loadingSections.value = true
  try {
    const data = await (homeOverviewEnabled && route.name === 'discover'
      ? listSections({ size: 20 }, true)
      : listSections({ size: 20 }))
    if (requestSeq === sectionsRequestSeq) sections.value = data.items
  } catch (_) {
  } finally {
    if (requestSeq === sectionsRequestSeq) loadingSections.value = false
  }
}

function toggleSections(): void {
  sectionsOpen.value = !sectionsOpen.value
  if (sectionsOpen.value) {
    loadSectionsData()
  }
}

function onAuthStateChanged(): void {
  adminRequestSeq += 1
  governanceAccess.value = null
  if (isLoggedIn.value) {
    loadGovernanceVisibility()
  }
}

onMounted(() => {
  if (sectionsOpen.value) loadSectionsData()
  loadGovernanceVisibility()
  window.addEventListener('auth-state-changed', onAuthStateChanged)
})

onBeforeUnmount(() => {
  adminRequestSeq += 1
  sectionsRequestSeq += 1
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
})
</script>

<style scoped>
.sidebar-section { padding-top: 4px; border-bottom: 1px solid var(--ui-border); padding-bottom: 8px; }
.sidebar-section:last-child { border-bottom: 0; }
.sidebar-task { display: flex; align-items: center; gap: 12px; padding: 8px 12px; border-radius: 8px; font-size: .875rem; font-weight: 500; }
.sidebar-task:hover { background: var(--ui-subtle); }
.sidebar-task.router-link-active { background: var(--ui-accent-soft); color: var(--ui-accent); }
.community-sidebar :deep(a), .community-sidebar :deep(button) { overflow-wrap: anywhere; }
.community-sidebar :deep(.text-gray-400) { color: var(--ui-muted); }
</style>
