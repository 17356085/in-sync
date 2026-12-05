<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { useHeaderTheme } from '@/components/header/useHeaderTheme'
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
    <h1 class="sr-only">我的</h1>

    <section class="mobile-me__panel ui-panel">
      <router-link v-if="isLoggedIn" :to="profileLink" class="mobile-me__identity" :aria-label="`查看 ${displayName} 的个人主页`">
        <span class="mobile-me__avatar" aria-hidden="true">{{ displayName.slice(0, 1).toUpperCase() }}</span>
        <strong class="min-w-0 truncate text-base">{{ displayName }}</strong>
        <UiIcon name="chevronRight" class="mobile-me__chevron" />
      </router-link>

      <div v-else class="mobile-me__guest">
        <h2 class="text-base font-semibold">尚未登录</h2>
        <button type="button" class="mobile-me__primary ui-button-primary" @click="openLogin">登录</button>
      </div>

      <nav v-if="isLoggedIn" class="mobile-me__links" aria-label="我的内容">
        <router-link to="/messages" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="message" class="mobile-me__icon" /><span>消息</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/threads" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="document" class="mobile-me__icon" /><span>我的帖子</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/posts" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="comment" class="mobile-me__icon" /><span>我的评论</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/bookmarks" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="bookmark" class="mobile-me__icon" /><span>我的收藏</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link to="/my/reports" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="report" class="mobile-me__icon" /><span>我的举报</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link v-if="canReviewReports" to="/admin/reports" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="shield" class="mobile-me__icon" /><span>举报审核</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <router-link v-if="isAdmin" to="/admin/community" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="building" class="mobile-me__icon" /><span>社区管理</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
      </nav>

      <nav class="mobile-me__links" aria-label="常用入口">
        <button type="button" class="mobile-me__link" @click="openHistory">
          <span class="mobile-me__link-main"><UiIcon name="history" class="mobile-me__icon" /><span>浏览历史</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </button>
        <router-link v-if="isLoggedIn" :to="{ name: 'settings' }" class="mobile-me__link">
          <span class="mobile-me__link-main"><UiIcon name="settings" class="mobile-me__icon" /><span>设置</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </router-link>
        <button type="button" class="mobile-me__link" @click="toggleTheme">
          <span class="mobile-me__link-main"><UiIcon :name="isDark ? 'sun' : 'moon'" class="mobile-me__icon" /><span>{{ themeLabel }}</span></span>
        </button>
        <button type="button" class="mobile-me__link" @click="openAiChat">
          <span class="mobile-me__link-main"><UiIcon name="activity" /><span>同频助手</span></span><span class="mobile-me__link-end" aria-hidden="true">›</span>
        </button>
      </nav>

      <button v-if="isLoggedIn" type="button" class="mobile-me__logout" @click="openLogoutConfirmation">退出登录</button>
    </section>

    <ConfirmDialog
      v-if="showLogoutConfirmation"
      title="退出登录？"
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
.mobile-me__link > .mobile-me__link-end {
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

.mobile-me__logout {
  width: 100%;
  justify-content: center;
  border: 0;
  background: transparent;
  color: var(--ui-danger);
  font: inherit;
}

.mobile-me__logout:hover,
.mobile-me__logout:focus-visible {
  background: var(--ui-danger-soft);
}

@media (min-width: 1024px) {
  .mobile-me__panel { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 24px; }
  .mobile-me__panel > :not(.mobile-me__links) { grid-column: 1 / -1; }
  .mobile-me__panel [aria-label="常用入口"]:nth-child(2) { grid-column: 1 / -1; }
}
@media (max-width: 640px) {
  .mobile-me__guest {
    align-items: flex-start;
    flex-direction: column;
  }

  .mobile-me__primary {
    width: 100%;
  }

}
</style>
