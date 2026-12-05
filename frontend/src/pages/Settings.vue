<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import SettingsAccount from '@/pages/SettingsAccount.vue'
import SettingsConnectedTab from '@/pages/settings/SettingsConnectedTab.vue'
import SettingsNotificationsTab from '@/pages/settings/SettingsNotificationsTab.vue'
import SettingsProfileTab from '@/pages/settings/SettingsProfileTab.vue'
import UiIcon from '@/components/UiIcon.vue'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { useConfirmDialog } from '@/composables/useConfirmDialog'

type SettingsTab = 'profile' | 'notifications' | 'connected' | 'account'

const route = useRoute()
const router = useRouter()

const tabs = [
  { key: 'profile', label: '资料设置', icon: 'profile' },
  { key: 'notifications', label: '通知管理', icon: 'bell' },
  { key: 'connected', label: '第三方关联', icon: 'link' },
  { key: 'account', label: '账号信息', icon: 'shield' },
] as const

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
const { confirmation, requestConfirmation, settleConfirmation } = useConfirmDialog()

function setTabDirty(tab: SettingsTab, dirty: boolean): void {
  if (tab !== selectedTab.value) return
  dirtyTabs[tab] = dirty
}

function getDirtyTabs(): SettingsTab[] {
  return tabs.filter((tab) => dirtyTabs[tab.key]).map((tab) => tab.key)
}

function confirmDiscardIfNeeded(tabKeys = getDirtyTabs()): boolean | Promise<boolean> {
  const dirtyKeys = tabKeys.filter((key) => dirtyTabs[key])
  if (!dirtyKeys.length) return true

  return requestConfirmation({
    title: '放弃未保存的更改？',
    confirmText: '放弃更改',
    cancelText: '继续编辑',
    danger: true,
  })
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

onBeforeRouteUpdate((to, from) => {
  const fromTab = normalizeTab(from.query.tab)
  const toTab = normalizeTab(to.query.tab)
  if (to.path === from.path && toTab === fromTab) return true
  return confirmDiscardIfNeeded(to.path === from.path ? [fromTab] : undefined)
})

onBeforeRouteLeave(() => confirmDiscardIfNeeded())
</script>

<template>
  <div class="ui-page settings-page">
    <h1 class="sr-only">设置</h1>
    <p v-if="hasDirtyDraft" class="sr-only" role="status">有未保存的更改</p>

    <div class="settings-layout ui-panel">
      <nav class="settings-nav" aria-label="设置导航">
        <div class="settings-tab-list">
          <button
            v-for="tab in tabs"
            :key="tab.key"
            type="button"
            class="settings-tab"
            :title="tab.label"
            :aria-current="selectedTab === tab.key ? 'page' : undefined"
            :disabled="navigationPending"
            @click="selectTab(tab.key)"
          >
            <UiIcon :name="tab.icon" class="settings-tab-icon" />
            <span class="settings-tab-label">{{ tab.label }}</span>
            <span v-if="dirtyTabs[tab.key]" class="settings-tab-dirty" aria-hidden="true" title="有未保存更改"></span>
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
    <ConfirmDialog
      v-if="confirmation"
      v-bind="confirmation"
      @confirm="settleConfirmation(true)"
      @cancel="settleConfirmation(false)"
    />
  </div>
</template>

<style scoped>
.settings-page {
  width: 100%;
  max-width: 1540px;
  margin-inline: 0 auto;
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

.settings-tab-icon { display: none; }

.settings-tab-dirty {
  flex: none;
  width: .45rem;
  height: .45rem;
  border-radius: 50%;
  color: #92400e;
  background: currentColor;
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
  .settings-layout { display: block; }
  .settings-nav {
    padding: 12px;
    border-right: 0;
    border-bottom: 1px solid var(--ui-border);
  }
  .settings-tab-list {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 6px;
    padding: 2px;
  }
  .settings-tab {
    position: relative;
    justify-content: center;
    min-height: 44px;
    padding-inline: 6px;
  }
  .settings-tab-icon { display: block; flex: none; }
  .settings-tab-label {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
    white-space: nowrap;
  }
  .settings-tab-dirty {
    position: absolute;
    inset-block-start: 6px;
    inset-inline-end: 6px;
  }
  .settings-content { padding: 20px 16px 24px; }
}

</style>
