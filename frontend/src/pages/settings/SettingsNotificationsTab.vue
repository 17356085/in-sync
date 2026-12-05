<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { listNotifications, markNotificationRead, NotificationReadAcknowledgementError } from '@/api/notifications'
import { getMyNotificationSettings, NotificationSettingsResponseError, updateMyNotificationSettings } from '@/api/notificationSettings'
import { formatAbsoluteTime, formatRelativeTime } from '@/composables/time'
import type { NotificationItem, NotificationSettings, PageResult } from '@/types'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'
import { subscribeNotificationChanges } from '@/composables/notificationSignals'
import UiIcon from '@/components/UiIcon.vue'

interface NotificationQuery {
  type: string
  unread: boolean
  page: number
  size: number
}

const notifQuery = ref<NotificationQuery>({ type: '', unread: false, page: 1, size: 20 })
const notifList = ref<PageResult<NotificationItem>>({ items: [], page: 1, size: 20, total: 0 })
const notifLoading = ref(false)
const notifError = ref('')
const notifActionError = ref('')
const settingsLoading = ref(false)
const settingsLoaded = ref(false)
const settingsError = ref('')
const settingsSaving = ref(false)
const settingsMessage = ref('')
const settingsMessageError = ref(false)
const savedPreferenceSnapshot = ref('')
const router = useRouter()
let notificationRequestSeq = 0
let settingsRequestSeq = 0
let notificationActionEpoch = 0
let notificationActionSerial = 0
const pendingReads = new Map<string, number>()
interface NotificationReadContext {
  token: string
  queryKey: string
  refreshPending: boolean
}

let notificationReadContext: NotificationReadContext | undefined
let disposed = false
const stopLiveUpdates = subscribeNotificationChanges(signal => {
  if (disposed) return
  if (signal === 'session') {
    notificationRequestSeq += 1; settingsRequestSeq += 1; notificationActionEpoch += 1
    notificationReadContext = undefined
    pendingReads.clear()
    notifList.value = { items: [], page: 1, size: 20, total: 0 }
    notifLoading.value = false
    notifError.value = ''
    notifActionError.value = ''
    settingsLoading.value = false
    settingsLoaded.value = false
    settingsError.value = ''
    settingsSaving.value = false
    settingsMessage.value = ''
    settingsMessageError.value = false
    savedPreferenceSnapshot.value = ''
    notifSettings.value = defaultNotificationSettings()
    return
  }
  const token = getStoredAccessToken()
  if (!hasRealToken(token) || document.visibilityState === 'hidden') return
  requestNotificationRefresh()
  if (signal === 'resync' && !settingsLoaded.value && !settingsLoading.value && !settingsSaving.value) {
    void loadNotificationSettings()
  }
})
const emit = defineEmits<{
  (event: 'dirty-change', dirty: boolean): void
}>()

const notificationPreferences = [
  { key: 'reply', label: '回复通知', description: '有人回复你的主题或回复时提醒' },
  { key: 'mention', label: '提及通知', description: '有人在主题或回复中提及你时提醒' },
  { key: 'like', label: '点赞通知', description: '有人点赞你的主题或回复时提醒' },
  { key: 'follow', label: '关注通知', description: '有人关注你时提醒' },
] as const

function defaultNotificationSettings(): NotificationSettings {
  return {
    inApp: { reply: true, mention: true, like: true, follow: true, system: true },
    email: { enabled: false, frequency: 'instant' },
  }
}

const notifSettings = ref<NotificationSettings>(defaultNotificationSettings())

function preferenceSnapshot(settings: NotificationSettings): string {
  return notificationPreferences.map(({ key }) => String(settings.inApp[key])).join('|')
}

const settingsDirty = computed(() => (
  settingsLoaded.value && preferenceSnapshot(notifSettings.value) !== savedPreferenceSnapshot.value
))
const canSaveSettings = computed(() => (
  settingsLoaded.value && !settingsLoading.value && !settingsError.value && !settingsSaving.value
))

function notificationQueryKey(query: NotificationQuery): string {
  return JSON.stringify([query.type, query.unread, query.page, query.size])
}

function requestNotificationRefresh(): void {
  if (disposed) return
  const token = getStoredAccessToken()
  if (!hasRealToken(token) || document.visibilityState === 'hidden') return
  const queryKey = notificationQueryKey(notifQuery.value)
  const currentContext = notificationReadContext
  if (currentContext && currentContext.token === token && currentContext.queryKey === queryKey) {
    currentContext.refreshPending = true
    return
  }
  void loadNotifications()
}

watch(settingsDirty, (dirty) => {
  emit('dirty-change', dirty)
}, { immediate: true })

watch(
  () => [notifQuery.value.type, notifQuery.value.unread],
  () => {
    if (!disposed) void loadNotifications()
  },
)

async function loadNotifications(): Promise<void> {
  if (disposed) return
  const token = getStoredAccessToken()
  const query = { ...notifQuery.value }
  const querySnapshot = notificationQueryKey(query)
  const readContext: NotificationReadContext = { token, queryKey: querySnapshot, refreshPending: false }
  notificationReadContext = readContext
  const requestSeq = ++notificationRequestSeq
  notifLoading.value = true
  notifError.value = ''
  notifActionError.value = ''
  const isCurrent = () => token === getStoredAccessToken()
    && !disposed
    && requestSeq === notificationRequestSeq
    && querySnapshot === notificationQueryKey(notifQuery.value)
    && notificationReadContext === readContext
  try {
    const data = await listNotifications({
      type: query.type || undefined,
      unread: query.unread,
      page: query.page,
      size: query.size,
    })
    if (!isCurrent() || readContext.refreshPending) return
    notifList.value = data
  } catch (_) {
    if (isCurrent() && !readContext.refreshPending) notifError.value = '加载通知失败，请重试。'
  } finally {
    if (isCurrent()) {
      notifLoading.value = false
      notificationReadContext = undefined
      if (
        readContext.refreshPending
        && !disposed
        && token === getStoredAccessToken()
        && hasRealToken(token)
        && document.visibilityState !== 'hidden'
        && querySnapshot === notificationQueryKey(notifQuery.value)
      ) {
        void loadNotifications()
      }
    }
  }
}

async function loadNotificationSettings(): Promise<void> {
  const token = getStoredAccessToken()
  const requestSeq = ++settingsRequestSeq
  settingsLoading.value = true
  settingsLoaded.value = false
  settingsError.value = ''
  settingsMessage.value = ''
  try {
    const data = await getMyNotificationSettings()
    if (token !== getStoredAccessToken() || disposed || requestSeq !== settingsRequestSeq) return
    notifSettings.value = { inApp: { ...data.inApp }, email: { ...data.email } }
    savedPreferenceSnapshot.value = preferenceSnapshot(data)
    settingsLoaded.value = true
  } catch (_) {
    if (token === getStoredAccessToken() && !disposed && requestSeq === settingsRequestSeq) settingsError.value = '通知偏好加载失败，暂时无法编辑或保存。'
  } finally {
    if (token === getStoredAccessToken() && !disposed && requestSeq === settingsRequestSeq) settingsLoading.value = false
  }
}

async function saveNotificationSettings(): Promise<void> {
  if (!canSaveSettings.value) return

  const token = getStoredAccessToken()
  const requestSeq = ++settingsRequestSeq
  settingsSaving.value = true
  settingsMessage.value = ''
  settingsMessageError.value = false
  const payload: NotificationSettings = {
    inApp: {
      reply: notifSettings.value.inApp.reply,
      mention: notifSettings.value.inApp.mention,
      like: notifSettings.value.inApp.like,
      follow: notifSettings.value.inApp.follow,
      system: true,
    },
    email: {
      enabled: false,
      frequency: notifSettings.value.email.frequency || 'instant',
    },
  }
  try {
    const data = await updateMyNotificationSettings(payload)
    if (token !== getStoredAccessToken() || disposed || requestSeq !== settingsRequestSeq) return
    savedPreferenceSnapshot.value = preferenceSnapshot(data)
    const currentInApp = notifSettings.value.inApp
    const mergedInApp = { ...data.inApp }
    notificationPreferences.forEach(({ key }) => {
      if (currentInApp[key] !== payload.inApp[key]) mergedInApp[key] = currentInApp[key]
    })
    notifSettings.value = { ...data, inApp: mergedInApp }
    settingsMessage.value = '保存成功'
  } catch (_) {
    if (token === getStoredAccessToken() && !disposed && requestSeq === settingsRequestSeq) {
      settingsMessageError.value = true
      settingsMessage.value = _ instanceof NotificationSettingsResponseError
        ? '保存结果暂未确认，请重试。'
        : '保存失败，请稍后重试。'
    }
  } finally {
    if (token === getStoredAccessToken() && !disposed && requestSeq === settingsRequestSeq) settingsSaving.value = false
  }
}

async function setNotificationRead(id: NotificationItem['id'], reportError = true): Promise<void> {
  const key = String(id)
  if (pendingReads.has(key)) return
  const token = getStoredAccessToken()
  const actionEpoch = notificationActionEpoch
  const actionSerial = ++notificationActionSerial
  if (disposed) return
  pendingReads.set(key, actionSerial)
  const isCurrent = () => token === getStoredAccessToken() && !disposed
    && actionEpoch === notificationActionEpoch && pendingReads.get(key) === actionSerial
  notifActionError.value = ''
  try {
    await markNotificationRead(id)
    if (!isCurrent()) return
    notifList.value = {
      ...notifList.value,
      items: notifList.value.items.map(item => item.id === id ? { ...item, read: true } : item),
    }
    // The new request also invalidates list snapshots started before this write committed.
    await loadNotifications()
  } catch (_) {
    if (reportError && isCurrent()) notifActionError.value = _ instanceof NotificationReadAcknowledgementError
      ? '已读结果暂未确认，请重试'
      : '标记已读失败，请稍后重试。'
  } finally {
    if (pendingReads.get(key) === actionSerial) pendingReads.delete(key)
  }
}

function notificationTypeLabel(type: NotificationItem['type'] | null): string {
  if (type === 'reply') return '回复通知'
  if (type === 'mention') return '提及通知'
  if (type === 'like') return '点赞通知'
  if (type === 'follow') return '关注通知'
  if (type === 'system') return '系统通知'
  return '通知'
}

function notificationStatusLabel(read: NotificationItem['read']): string {
  return read ? '已读' : '未读'
}

function notificationTitle(item: NotificationItem): string {
  return item.title?.trim() || notificationTypeLabel(item.type)
}

function notificationTimeLabel(value: NotificationItem['createdAt']): string {
  if (!value || !Number.isFinite(new Date(value).getTime())) return '时间未知'
  return formatRelativeTime(value) || formatAbsoluteTime(value)
}

function notificationAbsoluteTime(value: NotificationItem['createdAt']): string {
  if (!value || !Number.isFinite(new Date(value).getTime())) return ''
  return formatAbsoluteTime(value)
}

function notificationLink(item: NotificationItem): string {
  const directLink = String(item?.link || '').trim()
  if (directLink) {
    return directLink
  }
  const threadId = item?.threadId || (item?.targetType === 'thread' ? item?.targetId : null)
  if (!threadId) {
    return ''
  }
  const targetId = item?.targetType === 'post' ? item?.targetId : null
  return `/threads/${threadId}${targetId ? `#post-${targetId}` : ''}`
}

function notificationCanNavigate(item: NotificationItem): boolean {
  return Boolean(notificationLink(item))
}

async function openNotification(item: NotificationItem): Promise<void> {
  const link = notificationLink(item)
  if (!link) {
    return
  }
  const token = getStoredAccessToken()
  if (!item.read) void setNotificationRead(item.id, false)
  if (token !== getStoredAccessToken() || disposed) return
  await router.push(link)
}

onMounted(() => {
  void loadNotifications()
  void loadNotificationSettings()
})
onUnmounted(() => {
  stopLiveUpdates()
  disposed = true
  notificationRequestSeq += 1
  notificationReadContext = undefined
  settingsRequestSeq += 1
  notificationActionEpoch += 1
  pendingReads.clear()
})
</script>

<template>
  <div class="settings-tab-content">
    <section aria-labelledby="notification-preferences-title" class="settings-section">
      <div class="settings-section-heading">
        <div>
          <h2 id="notification-preferences-title">通知偏好</h2>
        </div>
      </div>
      <div v-if="settingsLoading" class="ui-muted text-sm" role="status" aria-live="polite">
        正在加载通知偏好...
      </div>
      <div v-else-if="settingsError" class="ui-error flex flex-col gap-3 text-sm" role="alert">
        <span>{{ settingsError }}</span>
        <button type="button" class="ui-button w-fit px-3 py-1.5 text-xs" @click="loadNotificationSettings">
          重试加载
        </button>
      </div>
      <div v-else-if="settingsLoaded" class="settings-preference-list">
        <label v-for="preference in notificationPreferences" :key="preference.key" :for="`notification-preference-${preference.key}`" class="settings-preference-row">
          <span class="settings-preference-copy">
            <span>{{ preference.label }}</span>
            <span>{{ preference.description }}</span>
          </span>
          <input :id="`notification-preference-${preference.key}`" v-model="notifSettings.inApp[preference.key]" type="checkbox" />
        </label>
        <div class="settings-preference-row settings-preference-fixed">
          <span class="settings-preference-copy">
            <span>系统通知</span>
            <span>系统通知由平台统一发送，当前不可关闭。</span>
          </span>
          <span class="ui-tag">固定开启</span>
        </div>
        <div class="settings-preference-row settings-preference-fixed">
          <span class="settings-preference-copy">
            <span>邮件通知</span>
            <span>邮件投递尚未实现，当前仅支持站内通知。</span>
          </span>
          <span class="ui-tag">暂不可用</span>
        </div>
      </div>
      <div class="settings-form-actions">
        <span v-if="settingsDirty" class="settings-dirty-note">有未保存的修改</span>
        <span v-if="settingsMessage" :class="['text-xs', settingsMessageError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300']" role="status" aria-live="polite">{{ settingsMessage }}</span>
        <button
          type="button"
          class="ui-button-primary"
          :disabled="!canSaveSettings"
          @click="saveNotificationSettings"
        >
          {{ settingsSaving ? '保存中...' : '保存通知设置' }}
        </button>
      </div>
    </section>

    <section aria-labelledby="notification-list-title" class="settings-section settings-section-last">
      <div class="settings-list-heading">
        <div class="settings-section-heading">
          <div>
            <h2 id="notification-list-title">通知列表</h2>
          </div>
        </div>
        <div class="settings-list-filters">
          <label for="notification-type-filter" class="sr-only">通知类型</label>
          <select id="notification-type-filter" v-model="notifQuery.type" aria-label="通知类型" class="ui-field notification-filter-select">
            <option value="">全部</option>
            <option value="reply">回复</option>
            <option value="mention">提及</option>
            <option value="like">点赞</option>
            <option value="follow">关注</option>
            <option value="system">系统</option>
          </select>
          <label class="ui-button notification-unread-filter">
            <input v-model="notifQuery.unread" type="checkbox" /> 仅未读
          </label>
          <button type="button" class="ui-icon-button notification-refresh" aria-label="刷新通知" title="刷新通知" @click="loadNotifications">
            <UiIcon name="refresh" />
          </button>
        </div>
      </div>
      <div>
        <div v-if="notifLoading" class="ui-muted text-sm" role="status" aria-live="polite">正在加载通知...</div>
        <div v-else-if="notifError" class="ui-error flex items-center justify-between gap-3 text-sm" role="alert">
          <span>{{ notifError }}</span>
          <button type="button" class="ui-button shrink-0 px-3 py-1.5 text-xs" @click="loadNotifications">
            重试
          </button>
        </div>
        <div v-else-if="!(notifList.items || []).length" class="ui-empty settings-empty">
          暂无通知
        </div>
        <ul v-else class="settings-notification-list" aria-label="通知列表">
          <li v-for="item in notifList.items || []" :key="item.id" class="settings-notification-row">
            <article>
              <div class="settings-notification-meta">
                <div class="flex flex-wrap items-center gap-2">
                  <span class="ui-tag">{{ notificationTypeLabel(item.type) }}</span>
                  <span :class="item.read ? 'ui-muted' : 'notification-unread'">{{ notificationStatusLabel(item.read) }}</span>
                </div>
                <time class="ui-muted text-[11px]" :datetime="item.createdAt || undefined" :title="notificationAbsoluteTime(item.createdAt)">
                  {{ notificationTimeLabel(item.createdAt) }}
                </time>
              </div>
              <div class="settings-notification-body">
                <div class="min-w-0">
                   <span class="notification-title">{{ notificationTitle(item) }}</span>
                   <span class="ui-muted mt-1 block">{{ item.content || '暂无详细内容' }}</span>
                </div>
                <div class="settings-notification-actions">
                  <button v-if="notificationCanNavigate(item)" type="button" class="ui-icon-button" :aria-label="`查看${notificationTitle(item)}`" title="查看通知" @click="openNotification(item)">
                    <UiIcon name="next" /><span class="sr-only">查看</span>
                  </button>
                  <button v-if="!item.read" type="button" class="ui-icon-button" aria-label="标记为已读" title="标记为已读" @click="setNotificationRead(item.id)">
                    <UiIcon name="check" /><span class="sr-only">标记为已读</span>
                  </button>
                </div>
              </div>
            </article>
          </li>
        </ul>
        <p v-if="notifActionError" class="mt-2 text-xs text-red-600 dark:text-red-400" role="alert">{{ notifActionError }}</p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.settings-tab-content { display: grid; gap: 24px; }
.settings-section { display: grid; gap: 16px; padding-bottom: 24px; border-bottom: 1px solid var(--ui-border); }
.settings-section-last { padding-bottom: 0; border-bottom: 0; }
.settings-section-heading h2 { color: var(--ui-ink); font-size: 1rem; font-weight: 700; line-height: 1.4; }
.settings-section-heading p { max-width: 64ch; margin-top: 4px; color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; }
.settings-preference-list { border-top: 1px solid var(--ui-border); }
.settings-preference-row { display: flex; align-items: center; justify-content: space-between; gap: 16px; min-height: 68px; padding: 12px 0; border-bottom: 1px solid var(--ui-border); cursor: pointer; }
.settings-preference-row:hover { background: color-mix(in srgb, var(--ui-subtle) 32%, transparent); }
.settings-preference-copy { display: grid; gap: 3px; min-width: 0; }
.settings-preference-copy > span:first-child { color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.settings-preference-copy > span:last-child { color: var(--ui-muted); font-size: .75rem; line-height: 1.5; }
.settings-preference-row input { width: 1.15rem; height: 1.15rem; flex: none; accent-color: var(--ui-accent); }
.settings-preference-fixed { cursor: default; }
.settings-preference-fixed:hover { background: transparent; }
.settings-form-actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; padding-top: 4px; }
.settings-dirty-note { margin-right: auto; color: #92400e; font-size: .75rem; font-weight: 600; }
.dark .settings-dirty-note { color: #fcd34d; }
.settings-list-heading { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.settings-list-filters { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; }
.notification-filter-select { width: auto; min-height: 38px; padding: 6px 10px; font-size: .75rem; }
.notification-unread-filter { min-height: 38px; padding: 6px 10px; font-size: .75rem; }
.notification-refresh { width: 44px; height: 44px; min-height: 44px; }
.notification-unread-filter { cursor: pointer; }
.notification-unread-filter input { width: 1rem; height: 1rem; accent-color: var(--ui-accent); }
.settings-empty { border: 1px dashed var(--ui-border); }
.settings-notification-list { border-top: 1px solid var(--ui-border); }
.settings-notification-row { padding: 16px 0; border-bottom: 1px solid var(--ui-border); }
.settings-notification-meta { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; font-size: .75rem; }
.notification-unread { color: var(--ui-accent); font-weight: 650; }
.settings-notification-body { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-top: 10px; font-size: .875rem; line-height: 1.55; }
.notification-title { display: block; color: var(--ui-ink); font-weight: 650; }
.settings-notification-actions { display: flex; flex: none; align-items: center; gap: 8px; }
.settings-notification-actions .ui-button { min-height: 34px; padding: 5px 9px; font-size: .75rem; }
@media (max-width: 680px) {
  .settings-list-heading { display: block; }
  .settings-list-filters { justify-content: flex-start; margin-top: 12px; }
}
@media (max-width: 520px) {
  .settings-notification-body { display: block; }
  .settings-notification-actions { margin-top: 12px; }
  .settings-form-actions > .ui-button-primary { flex: 1 1 auto; }
}
</style>
