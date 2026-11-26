<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { useHeaderTheme } from '@/components/header/useHeaderTheme'
import { safeBack as navigateBackSafely } from '@/utils/router'
import { setPendingAuthRedirect } from '@/utils/authStorage'
import { getStoredAccessToken } from '@/utils/authStorage'
import { getGovernanceMe, type GovernanceMe } from '@/api/governance'

const router = useRouter()
const authStore = useAuthStore()
const { isLoggedIn, user } = storeToRefs(authStore)
const { isDark, themeLabel, toggleTheme } = useHeaderTheme()
const showLogoutConfirmation = ref(false)
interface LogoutConfirmationSnapshot {
  token: string
  generation: number
}
const logoutConfirmationSnapshot = ref<LogoutConfirmationSnapshot | null>(null)
const governanceAccess = ref<GovernanceMe | null>(null)
let governanceRequestSeq = 0

const userId = computed(() => user.value?.id ?? user.value?.userId ?? null)
const displayName = computed(() => user.value?.nickname || user.value?.username || '我的账户')
const profileLink = computed(() => (
  userId.value == null
    ? { name: 'users' }
    : { name: 'user-profile', params: { id: userId.value } }
))
const isAdmin = computed(() => governanceAccess.value?.admin === true)
const canReviewReports = computed(() => isAdmin.value || (governanceAccess.value?.moderatedSectionIds.length || 0) > 0)

async function loadGovernanceLinks(): Promise<void> {
  const requestSeq = ++governanceRequestSeq
  governanceAccess.value = null
  if (!isLoggedIn.value) return
  const token = getStoredAccessToken()
  const generation = authStore.getAuthGeneration()
  try {
    const access = await getGovernanceMe()
    if (requestSeq === governanceRequestSeq && isLoggedIn.value && getStoredAccessToken() === token && authStore.isAuthGenerationCurrent(generation)) {
      governanceAccess.value = access
    }
  } catch (_) {
    if (requestSeq === governanceRequestSeq) governanceAccess.value = null
  }
}

function isLogoutConfirmationCurrent(): boolean {
  const snapshot = logoutConfirmationSnapshot.value
  return showLogoutConfirmation.value
    && snapshot !== null
    && isLoggedIn.value
    && getStoredAccessToken() === snapshot.token
    && authStore.isAuthGenerationCurrent(snapshot.generation)
}

function closeLogoutConfirmation(): void {
  showLogoutConfirmation.value = false
  logoutConfirmationSnapshot.value = null
}

function onAuthStateChanged(): void {
  if (showLogoutConfirmation.value && !isLogoutConfirmationCurrent()) closeLogoutConfirmation()
  void loadGovernanceLinks()
}

function safeBack(): void {
  navigateBackSafely(router)
}

function openLogin(): void {
  window.dispatchEvent(new CustomEvent('open-login-modal', { detail: { source: 'mobile-me' } }))
}

function openAiChat(): void {
  window.dispatchEvent(new CustomEvent('open-ai-chat'))
}

function openHistory(): void {
  if (isLoggedIn.value) {
    void router.push('/history')
  } else {
    setPendingAuthRedirect('/history')
    openLogin()
  }
}

function openLogoutConfirmation(): void {
  if (showLogoutConfirmation.value || !isLoggedIn.value) return
  const token = getStoredAccessToken()
  if (!token) return
  logoutConfirmationSnapshot.value = { token, generation: authStore.getAuthGeneration() }
  showLogoutConfirmation.value = true
}

function confirmLogout(): void {
  if (!isLogoutConfirmationCurrent()) {
    closeLogoutConfirmation()
    return
  }
  closeLogoutConfirmation()
  authStore.logout()
}

onMounted(() => {
  window.addEventListener('auth-state-changed', onAuthStateChanged)
  void loadGovernanceLinks()
})

onBeforeUnmount(() => {
  governanceRequestSeq += 1
  closeLogoutConfirmation()
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
})
</script>

<template>
  <section class="mobile-me ui-page">
    <header class="mobile-me__header ui-page-header">
      <div class="min-w-0">
        <p class="mobile-me__eyebrow">账户中心</p>
        <h1 class="ui-title">我的</h1>
        <p class="ui-description">管理资料、内容与社区入口</p>
      </div>
      <button type="button" class="mobile-me__back ui-button" aria-label="返回上一页" title="返回上一页" @click="safeBack">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true">
          <path d="m15 5-7 7 7 7" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <span>返回</span>
      </button>
    </header>

    <section class="mobile-me__panel ui-panel">
      <router-link v-if="isLoggedIn" :to="profileLink" class="mobile-me__identity">
        <span class="mobile-me__avatar" aria-hidden="true">{{ displayName.slice(0, 1).toUpperCase() }}</span>
        <span class="min-w-0">
          <strong class="block truncate text-base">{{ displayName }}</strong>
          <span class="block truncate text-sm text-[var(--ui-muted)]">查看个人主页与公开内容</span>
        </span>
        <svg class="mobile-me__chevron" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true">
          <path d="m9 5 7 7-7 7" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
      </router-link>

      <div v-else class="mobile-me__guest">
        <div>
          <h2 class="text-base font-semibold">登录后管理你的账户</h2>
          <p class="mt-1 text-sm text-[var(--ui-muted)]">登录即可查看个人资料、帖子和收藏。</p>
        </div>
        <button type="button" class="mobile-me__primary ui-button-primary" @click="openLogin">登录</button>
      </div>

      <div v-if="isLoggedIn" class="mobile-me__links" aria-label="我的内容">
        <p class="mobile-me__section-title">我的内容</p>
        <router-link to="/messages" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M5 6.5A2.5 2.5 0 0 1 7.5 4h9A2.5 2.5 0 0 1 19 6.5v6a2.5 2.5 0 0 1-2.5 2.5h-4.1L8 19v-4H7.5A2.5 2.5 0 0 1 5 12.5v-6Z" stroke-width="1.7" stroke-linejoin="round" /></svg><span>消息</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/threads" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M5 5.5h14v10H9l-4 3v-13Z" stroke-width="1.7" stroke-linejoin="round" /><path d="M8 9h8M8 12h5" stroke-width="1.7" stroke-linecap="round" /></svg><span>我的帖子</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/posts" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M6 5h12v14H6z" stroke-width="1.7" stroke-linejoin="round" /><path d="M9 9h6M9 12h6M9 15h4" stroke-width="1.7" stroke-linecap="round" /></svg><span>我的评论</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/bookmarks" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M7 4.5h10v15l-5-3-5 3v-15Z" stroke-width="1.7" stroke-linejoin="round" /></svg><span>我的收藏</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/reports" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M6 4.5h12v15H6z" stroke-width="1.7" stroke-linejoin="round" /><path d="M9 8.5h6M9 12h6M9 15.5h3" stroke-width="1.7" stroke-linecap="round" /></svg><span>我的举报</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link v-if="canReviewReports" to="/admin/reports" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M12 4.5 19 7v5.2c0 3.5-2.1 6.2-7 7.8-4.9-1.6-7-4.3-7-7.8V7l7-2.5Z" stroke-width="1.7" stroke-linejoin="round" /><path d="m9.5 12 1.7 1.7 3.5-3.5" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" /></svg><span>举报审核</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link v-if="isAdmin" to="/admin/community" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M5 18.5h14M7 18.5V9.5h10v9M9 9.5V6h6v3.5M9.5 13h5M9.5 16h5" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" /></svg><span>社区管理</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
      </div>

      <div class="mobile-me__links" aria-label="常用入口">
        <p class="mobile-me__section-title">常用入口</p>
        <button type="button" class="mobile-me__link" @click="openHistory">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><circle cx="12" cy="12" r="7.5" stroke-width="1.7" /><path d="M12 8v4l2.5 1.5" stroke-width="1.7" stroke-linecap="round" /></svg><span>浏览历史</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </button>
        <router-link v-if="isLoggedIn" :to="{ name: 'settings' }" class="mobile-me__link">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="m12 4 1.1 1.9 2.2.5.5 2.2L17.7 10l-1.9 1.1-.5 2.2-2.2.5L12 15.7l-1.1-1.9-2.2-.5-.5-2.2L6.3 10l1.9-1.1.5-2.2 2.2-.5L12 4Z" stroke-width="1.5" stroke-linejoin="round" /><circle cx="12" cy="10" r="2.2" stroke-width="1.5" /></svg><span>设置</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <button type="button" class="mobile-me__link" @click="toggleTheme">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><circle cx="12" cy="12" r="3.2" stroke-width="1.7" /><path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6 7 7M17 17l1.4 1.4M18.4 5.6 17 7M7 17l-1.4 1.4" stroke-width="1.7" stroke-linecap="round" /></svg><span>{{ themeLabel }}</span></span>
          <span class="mobile-me__theme-state" aria-hidden="true">{{ isDark ? '夜间' : '白天' }}</span>
        </button>
        <button type="button" class="mobile-me__link" @click="openAiChat">
          <span class="mobile-me__link-main"><svg class="mobile-me__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M5 6.5A2.5 2.5 0 0 1 7.5 4h9A2.5 2.5 0 0 1 19 6.5v6a2.5 2.5 0 0 1-2.5 2.5H12l-3.5 3v-3h-1A2.5 2.5 0 0 1 5 12.5v-6Z" stroke-width="1.7" stroke-linejoin="round" /><path d="M9 9.5h6M9 12h3" stroke-width="1.7" stroke-linecap="round" /></svg><span>AI 助手</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </button>
      </div>

      <button v-if="isLoggedIn" type="button" class="mobile-me__logout" @click="openLogoutConfirmation">退出登录</button>
    </section>

    <ConfirmDialog
      v-if="showLogoutConfirmation"
      title="退出登录？"
      message="退出后仍可浏览公开内容，登录后可继续管理账户。"
      confirm-text="确认退出"
      cancel-text="取消"
      @confirm="confirmLogout"
      @cancel="closeLogoutConfirmation"
    />
  </section>
</template>

<style scoped>
.mobile-me {
  --mobile-me-gap: 12px;
  max-width: 1320px;
}

.mobile-me__header {
  align-items: center;
}

.mobile-me__eyebrow {
  margin-bottom: 2px;
  color: var(--ui-accent);
  font-size: .75rem;
  font-weight: 700;
  letter-spacing: .08em;
}

.mobile-me__back {
  min-height: 48px;
}

.mobile-me__back svg {
  width: 20px;
  height: 20px;
}

.mobile-me__panel {
  overflow: hidden;
}

.mobile-me__identity,
.mobile-me__guest,
.mobile-me__link,
.mobile-me__logout {
  display: flex;
  min-height: 48px;
  align-items: center;
  gap: var(--mobile-me-gap);
  padding: 12px 16px;
  color: var(--ui-ink);
  text-decoration: none;
}

.mobile-me__identity {
  min-height: 84px;
  padding-block: 18px;
}

.mobile-me__identity,
.mobile-me__guest,
.mobile-me__links + .mobile-me__links {
  border-bottom: 1px solid var(--ui-border);
}

.mobile-me__identity:hover,
.mobile-me__identity:focus-visible,
.mobile-me__link:hover,
.mobile-me__link:focus-visible {
  background: var(--ui-subtle);
}

.mobile-me__avatar {
  display: inline-flex;
  width: 40px;
  height: 40px;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  border-radius: 999px;
  background: var(--ui-accent-soft);
  color: var(--ui-accent);
  font-weight: 700;
}

.mobile-me__chevron,
.mobile-me__link > span:last-child {
  width: 20px;
  height: 20px;
  flex: 0 0 auto;
  margin-left: auto;
  color: var(--ui-muted);
  text-align: center;
}

.mobile-me__guest {
  justify-content: space-between;
  gap: 16px;
}

.mobile-me__primary,
.mobile-me__logout {
  min-height: 48px;
  border-radius: 10px;
  font-weight: 600;
}

.mobile-me__primary {
  flex: 0 0 auto;
  padding: 10px 20px;
}

.mobile-me__links {
  border-bottom: 1px solid var(--ui-border);
}

.mobile-me__section-title {
  margin: 0;
  padding: 13px 16px 6px;
  color: var(--ui-muted);
  font-size: .72rem;
  font-weight: 700;
  letter-spacing: .06em;
}

.mobile-me__link {
  width: 100%;
  justify-content: space-between;
  border: 0;
  background: transparent;
  font: inherit;
  text-align: left;
}

.mobile-me__link-main {
  display: inline-flex;
  min-width: 0;
  align-items: center;
  gap: 12px;
}

.mobile-me__icon {
  width: 20px;
  height: 20px;
  flex: 0 0 auto;
  color: var(--ui-muted);
}

.mobile-me__link-end {
  margin-left: auto;
  color: var(--ui-muted);
  font-size: 1.25rem;
  line-height: 1;
}

.mobile-me__theme-state {
  margin-left: auto;
  color: var(--ui-muted);
  font-size: .8rem;
}

.mobile-me__logout {
  width: 100%;
  justify-content: center;
  border: 0;
  background: transparent;
  color: #b42318;
  font: inherit;
}

.mobile-me__logout:hover,
.mobile-me__logout:focus-visible {
  background: #fff1f0;
}

.dark .mobile-me__logout {
  color: #fca5a5;
}

.dark .mobile-me__logout:hover,
.dark .mobile-me__logout:focus-visible {
  background: #3b2030;
}

@media (min-width: 1024px) {
  .mobile-me__panel { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 24px; }
  .mobile-me__panel > :not(.mobile-me__links) { grid-column: 1 / -1; }
  .mobile-me__panel [aria-label="常用入口"]:nth-child(2) { grid-column: 1 / -1; }
}
@media (max-width: 640px) {
  .mobile-me__header {
    align-items: flex-start;
  }

  .mobile-me__guest {
    align-items: flex-start;
    flex-direction: column;
  }

  .mobile-me__primary {
    width: 100%;
  }

  .mobile-me__header {
    padding-inline: 2px;
  }
}
</style>
