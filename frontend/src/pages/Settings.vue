<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import SettingsAccount from '@/pages/SettingsAccount.vue'
import SettingsConnectedTab from '@/pages/settings/SettingsConnectedTab.vue'
import SettingsNotificationsTab from '@/pages/settings/SettingsNotificationsTab.vue'
import SettingsProfileTab from '@/pages/settings/SettingsProfileTab.vue'

type SettingsTab = 'profile' | 'notifications' | 'connected' | 'account'

const route = useRoute()
const router = useRouter()

const tabs: Array<{ key: SettingsTab; label: string }> = [
  { key: 'profile', label: '资料设置' },
  { key: 'notifications', label: '通知管理' },
  { key: 'connected', label: '第三方关联' },
  { key: 'account', label: '账号信息' },
]

function normalizeTab(value: unknown): SettingsTab {
  const raw = Array.isArray(value) ? value[0] : value
  return tabs.some((tab) => tab.key === raw) ? raw as SettingsTab : 'profile'
}

const selectedTab = computed<SettingsTab>(() => normalizeTab(route.query.tab))
const dirtyTabs = reactive<Record<SettingsTab, boolean>>({
  profile: false,
  notifications: false,
  connected: false,
  account: false,
})
const hasDirtyDraft = computed(() => tabs.some((tab) => dirtyTabs[tab.key]))
const navigationPending = ref(false)
const navigationError = ref('')

function setTabDirty(tab: SettingsTab, dirty: boolean): void {
  if (tab !== selectedTab.value) return
  dirtyTabs[tab] = dirty
}

function getDirtyTabs(): SettingsTab[] {
  return tabs.filter((tab) => dirtyTabs[tab.key]).map((tab) => tab.key)
}

function confirmDiscardIfNeeded(tabKeys = getDirtyTabs()): boolean {
  const dirtyKeys = tabKeys.filter((key) => dirtyTabs[key])
  if (!dirtyKeys.length) return true

  return window.confirm('当前设置页有未保存的更改，确定放弃这些更改吗？')
}

function selectTab(tab: SettingsTab): void {
  if (tab === selectedTab.value || navigationPending.value) return

  navigationPending.value = true
  navigationError.value = ''
  void router.push({
    path: route.path,
    query: { ...route.query, tab },
  }).then(() => {
    navigationError.value = ''
  }).catch(() => {
    navigationError.value = '页面切换失败，草稿仍保留，请重试。'
  }).finally(() => {
    navigationPending.value = false
  })
}

watch(selectedTab, (toTab, fromTab) => {
  if (toTab === fromTab) return
  dirtyTabs[fromTab] = false
  navigationError.value = ''
})

function onBeforeUnload(event: BeforeUnloadEvent): void {
  if (!hasDirtyDraft.value) return
  event.preventDefault()
  event.returnValue = ''
}

onBeforeRouteUpdate((to, from) => {
  const fromTab = normalizeTab(from.query.tab)
  const toTab = normalizeTab(to.query.tab)
  if (to.path === from.path && toTab === fromTab) return true
  return confirmDiscardIfNeeded(to.path === from.path ? [fromTab] : undefined)
})

onBeforeRouteLeave(() => confirmDiscardIfNeeded())

onMounted(() => {
  window.addEventListener('beforeunload', onBeforeUnload)
})

onUnmounted(() => {
  window.removeEventListener('beforeunload', onBeforeUnload)
})
</script>

<template>
  <div class="ui-page settings-page">
    <header class="settings-heading">
      <div>
        <h1 class="ui-title">设置</h1>
        <p class="ui-description">管理你的公开资料、通知偏好和账号安全。敏感操作会在提交前再次验证身份。</p>
      </div>
      <span v-if="hasDirtyDraft" class="settings-draft-state" role="status">有未保存的更改</span>
    </header>

    <div class="settings-layout ui-panel">
      <nav class="settings-nav" aria-label="设置导航">
        <div class="settings-nav-heading" aria-hidden="true">
          <span class="settings-nav-label">账户设置</span>
          <span class="settings-nav-count">{{ tabs.length }} 项</span>
        </div>
        <div class="settings-tab-list">
          <button
            v-for="tab in tabs"
            :key="tab.key"
            type="button"
            class="settings-tab"
            :aria-current="selectedTab === tab.key ? 'page' : undefined"
            :disabled="navigationPending"
            @click="selectTab(tab.key)"
          >
            <span>{{ tab.label }}</span>
            <span v-if="dirtyTabs[tab.key]" class="settings-tab-dirty" aria-label="有未保存更改">未保存</span>
          </button>
        </div>
      </nav>

      <section class="settings-content">
        <p v-if="navigationError" class="settings-navigation-error" role="alert">{{ navigationError }}</p>
        <SettingsProfileTab v-if="selectedTab === 'profile'" @dirty-change="setTabDirty('profile', $event)" />
        <SettingsNotificationsTab v-else-if="selectedTab === 'notifications'" @dirty-change="setTabDirty('notifications', $event)" />
        <SettingsConnectedTab v-else-if="selectedTab === 'connected'" />

        <SettingsAccount v-else @dirty-change="setTabDirty('account', $event)" />
      </section>
    </div>
  </div>
</template>

<style scoped>
.settings-page {
  width: 100%;
  max-width: 1540px;
  margin-inline: 0 auto;
}

.settings-heading {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 20px;
}

.settings-draft-state {
  flex: none;
  border: 1px solid color-mix(in srgb, #a16207 30%, var(--ui-border));
  border-radius: 999px;
  padding: 5px 10px;
  color: #854d0e;
  background: #fefce8;
  font-size: .75rem;
  font-weight: 600;
}

.dark .settings-draft-state {
  color: #fde68a;
  background: #422006;
  border-color: #854d0e;
}

.settings-layout {
  display: grid;
  grid-template-columns: 190px minmax(0, 1fr);
  overflow: hidden;
}

.settings-nav {
  padding: 20px 12px;
  border-right: 1px solid var(--ui-border);
  background: color-mix(in srgb, var(--ui-subtle) 58%, var(--ui-surface));
}

.settings-nav-heading {
  display: none;
}

.settings-nav-label {
  color: var(--ui-ink);
  font-size: .75rem;
  font-weight: 700;
}

.settings-nav-count {
  color: var(--ui-muted);
  font-size: .7rem;
}

.settings-tab-list {
  display: grid;
  gap: 3px;
}

.settings-tab {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  min-height: 40px;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: var(--ui-muted);
  background: transparent;
  font-size: .875rem;
  font-weight: 600;
  text-align: left;
  transition: background-color 180ms ease-out, border-color 180ms ease-out, color 180ms ease-out;
}

.settings-tab:hover:not(:disabled) {
  color: var(--ui-ink);
  background: color-mix(in srgb, var(--ui-surface) 78%, var(--ui-subtle));
}

.settings-tab[aria-current='page'] {
  border-color: color-mix(in srgb, var(--ui-accent) 36%, var(--ui-border));
  color: var(--ui-accent);
  background: var(--ui-accent-soft);
}

.settings-tab-dirty {
  flex: none;
  color: #92400e;
  font-size: .68rem;
  font-weight: 600;
}

.dark .settings-tab-dirty { color: #fcd34d; }

.settings-content {
  min-width: 0;
  padding: 24px 28px 28px;
}

.settings-navigation-error {
  margin-bottom: 16px;
  padding: 10px 12px;
  border: 1px solid #fecaca;
  border-radius: 8px;
  color: #991b1b;
  background: #fff1f2;
  font-size: .875rem;
}

.dark .settings-navigation-error {
  border-color: #9f3451;
  color: #fecdd3;
  background: #3b2030;
}

@media (max-width: 760px) {
  .settings-heading { align-items: flex-start; margin-bottom: 16px; }
  .settings-layout { display: block; }
  .settings-nav {
    padding: 12px;
    border-right: 0;
    border-bottom: 1px solid var(--ui-border);
  }
  .settings-nav-heading { display: none; }
  .settings-tab-list {
    display: flex;
    gap: 6px;
    overflow-x: auto;
    padding: 2px;
    scrollbar-width: none;
  }
  .settings-tab-list::-webkit-scrollbar { display: none; }
  .settings-tab {
    width: auto;
    min-width: max-content;
    min-height: 40px;
    padding-inline: 12px;
  }
  .settings-content { padding: 20px 16px 24px; }
}

@media (max-width: 420px) {
  .settings-heading { display: block; }
  .settings-draft-state { display: inline-flex; margin-top: 10px; }
}
</style>
