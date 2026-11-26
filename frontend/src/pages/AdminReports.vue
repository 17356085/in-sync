<template>
  <section class="ui-page admin-page admin-reports-page">
    <header class="admin-heading">
      <div>
        <p class="admin-kicker">社区协作</p>
        <h1 class="ui-title">举报审核</h1>
        <p class="ui-description admin-description">
          {{ roleDescription }}举报内容会按服务器确认的分区范围显示；每次处理都需要留下理由。
        </p>
      </div>
      <button v-if="adminState === 'allowed'" type="button" class="ui-icon-button admin-refresh" aria-label="刷新列表" title="刷新列表" :disabled="loading || pendingReportId !== null" @click="refreshReports">
        <UiIcon name="refresh" />
      </button>
    </header>

    <section v-if="adminState === 'checking'" class="ui-panel ui-empty" role="status" aria-live="polite">正在验证审核权限...</section>

    <section v-else-if="adminState === 'denied'" class="ui-error" role="alert" aria-live="assertive">
      <h2>无权访问举报审核</h2>
      <p class="mt-2">{{ accessError || '当前账号没有可用的审核范围。' }}登录状态不会因此被退出。</p>
      <button type="button" class="ui-button mt-4 border-red-200 text-red-700 dark:border-red-800 dark:text-red-200" @click="verifyAccess">重新验证</button>
    </section>

    <section v-else-if="adminState === 'error'" class="ui-error" role="alert" aria-live="assertive">
      <h2>审核权限验证失败</h2>
      <p class="mt-2">{{ accessError }}</p>
      <button type="button" class="ui-button mt-4 border-red-200 text-red-700 dark:border-red-800 dark:text-red-200" @click="verifyAccess">重试</button>
    </section>

    <template v-else-if="adminState === 'allowed'">
      <p class="admin-scope-note" role="status">
        {{ roleSummary }}
      </p>
      <p v-if="feedback" class="admin-feedback" role="status" aria-live="polite">{{ feedback }}</p>
      <p v-if="actionError" class="ui-error admin-feedback-error" role="alert" aria-live="assertive">{{ actionError }}</p>

      <section class="ui-panel admin-record-panel">
        <form class="admin-filter-bar" @submit.prevent="submitFilters">
          <div class="admin-filter-label">
            <label for="report-status">显示状态</label>
            <span>按审核队列筛选</span>
          </div>
          <select id="report-status" v-model="selectedStatus" class="ui-field admin-filter-select" :disabled="loading || pendingReportId !== null">
            <option v-for="status in statusOptions" :key="status.value" :value="status.value">{{ status.label }}</option>
          </select>
          <button type="submit" class="ui-button-primary admin-filter-submit" :disabled="loading || pendingReportId !== null">应用筛选</button>
        </form>

        <div v-if="loading" class="space-y-3 p-4" role="status" aria-live="polite">
          <div v-for="index in 3" :key="index" class="ui-skeleton h-24 w-full"></div>
        </div>

        <div v-else-if="reportsError" class="ui-error m-4" role="alert" aria-live="assertive">
          <p>{{ reportsError }}</p>
          <button type="button" class="ui-button mt-3" @click="refreshReports">重试</button>
        </div>

        <div v-else-if="reports.length === 0" class="ui-empty" role="status" aria-live="polite">
          <h2>{{ selectedStatus === 'PENDING' ? '当前没有待处理举报' : '没有符合条件的举报' }}</h2>
          <p>{{ selectedStatus === 'PENDING' ? '新的举报会在这里出现。' : '可以切换状态查看其他审核记录。' }}</p>
        </div>

        <ul v-else class="admin-record-list">
          <li v-for="report in reports" :key="String(report.id)" class="admin-record-row">
            <div class="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
              <div class="min-w-0 space-y-3">
                <div class="admin-record-meta">
                  <span class="ui-tag">{{ targetTypeLabel(report.targetType) }}</span>
                  <span class="ui-tag">{{ statusLabel(report.status) }}</span>
                  <span>举报编号 #{{ report.id }}</span>
                </div>
                <div class="admin-record-details">
                  <span>原因：{{ reasonLabel(report.reason) }}</span>
                  <span>举报人 #{{ report.reporterId }}</span>
                  <time :datetime="report.createdAt">{{ formatDate(report.createdAt) }}</time>
                </div>
                <p class="admin-record-detail">{{ report.detail || '未提供补充说明' }}</p>
                <p v-if="report.resolutionReason" class="admin-record-resolution">处理理由：{{ report.resolutionReason }}</p>
                  <p v-if="report.chatEvidence" class="admin-chat-evidence">{{ report.chatEvidence }}</p>
                  <p v-if="report.chatEvidenceUnavailable" class="admin-record-resolution">聊天证据暂不可用。</p>
                  <p v-if="report.pendingAction" class="admin-record-resolution">正在等待聊天服务确认{{ actionLabel(report.pendingAction) }}。</p>
                  <div class="admin-record-links">
                  <RouterLink v-if="threadPath(report)" :to="threadPath(report) || ''" class="font-medium text-[var(--ui-accent)] underline underline-offset-2 hover:no-underline">查看相关帖子</RouterLink>
                  <span>目标 #{{ report.targetId }}</span>
                  <span v-if="report.reviewerId !== null && report.reviewerId !== undefined">处理人 #{{ report.reviewerId }}</span>
                </div>
              </div>

              <div v-if="canResolve(report)" class="admin-record-actions">
                <button v-if="report.status === 'PENDING'" type="button" class="ui-button" :disabled="pendingReportId !== null" @click="openResolution(report, 'DISMISS')">驳回举报</button>
                <button v-if="report.status === 'PENDING'" type="button" class="ui-button border-red-200 text-red-700 hover:bg-red-50 dark:border-red-900/70 dark:text-red-300 dark:hover:bg-red-950/40" :disabled="pendingReportId !== null" @click="openResolution(report, 'HIDE')">隐藏内容</button>
                <button v-if="report.status === 'HIDDEN'" type="button" class="ui-button-primary" :disabled="pendingReportId !== null" @click="openResolution(report, 'RESTORE')">恢复内容</button>
              </div>
            </div>

            <form v-if="activeResolution?.id === report.id" class="admin-resolution-form" @submit.prevent="submitResolution(report)">
              <label :for="`resolution-reason-${report.id}`">{{ actionLabel(activeResolution.action) }}理由（必填）</label>
              <textarea :id="`resolution-reason-${report.id}`" v-model="resolutionReason" class="ui-field mt-2 min-h-24 resize-y" maxlength="500" required aria-describedby="resolution-reason-help" placeholder="说明审核依据，1–500 个字符"></textarea>
              <p id="resolution-reason-help" class="mt-1 text-xs text-[var(--ui-muted)]">理由会写入审核记录，提交失败时会保留。</p>
              <p v-if="reasonError" class="mt-2 text-sm text-red-700 dark:text-red-300" role="alert">{{ reasonError }}</p>
              <div class="mt-3 flex flex-wrap gap-2">
                <button type="submit" class="ui-button-primary" :disabled="pendingReportId !== null">确认{{ actionLabel(activeResolution.action) }}</button>
                <button type="button" class="ui-button" :disabled="pendingReportId !== null" @click="cancelResolution">取消</button>
              </div>
            </form>
          </li>
        </ul>

        <nav v-if="!loading && !reportsError && totalPages > 1" class="flex flex-col gap-3 border-t border-[var(--ui-border)] px-4 py-4 text-sm sm:flex-row sm:items-center sm:justify-between" aria-label="举报列表分页">
          <span class="text-[var(--ui-muted)]">共 {{ total }} 条举报</span>
          <div class="ui-pagination-controls">
            <button type="button" class="ui-button" :disabled="currentPage <= 1 || loading || pendingReportId !== null" @click="goToPage(currentPage - 1)">上一页</button>
            <span class="ui-page-position ui-muted">第 {{ currentPage }} / {{ totalPages }} 页</span>
            <button type="button" class="ui-button" :disabled="currentPage >= totalPages || loading || pendingReportId !== null" @click="goToPage(currentPage + 1)">下一页</button>
          </div>
        </nav>
      </section>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import {
  listAdminReports,
  resolveAdminReport,
  validateAdminReportReason,
  type AdminReport,
  type AdminReportAction,
  type AdminReportStatus,
} from '@/api/admin'
import { getGovernanceMe, type GovernanceMe } from '@/api/governance'
import { useAuthStore } from '@/stores/auth'
import { getStoredAccessToken } from '@/utils/authStorage'
import UiIcon from '@/components/UiIcon.vue'
import type { Id } from '@/types'

type AdminViewState = 'checking' | 'allowed' | 'denied' | 'error'
type GovernanceRole = 'admin' | 'moderator'
interface ResolutionDraft { id: Id; action: AdminReportAction }
interface SessionSnapshot { token: string; generation: number }

const PAGE_SIZE = 20
const statusOptions: Array<{ value: AdminReportStatus; label: string }> = [
  { value: 'PENDING', label: '待处理' },
  { value: 'HIDDEN', label: '已隐藏' },
  { value: 'DISMISSED', label: '已驳回' },
  { value: 'RESTORED', label: '已恢复' },
]
const targetTypeLabels: Record<string, string> = { THREAD: '帖子', POST: '评论', CHAT_MESSAGE: '聊天消息' }
const reasonLabels: Record<string, string> = { SPAM: '垃圾内容', HARASSMENT: '骚扰或辱骂', ABUSE: '辱骂或骚扰', ILLEGAL: '违规内容', ADULT: '不当内容', COPYRIGHT: '侵权内容', OTHER: '其他' }
const statusLabels: Record<string, string> = { PENDING: '待处理', DISMISSED: '已驳回', HIDDEN: '已隐藏', RESTORED: '已恢复', RESOLVED: '已处理' }

const adminState = ref<AdminViewState>('checking')
const role = ref<GovernanceRole | null>(null)
const governance = ref<GovernanceMe | null>(null)
const accessError = ref('暂时无法确认审核权限，请稍后重试。')
const reports = ref<AdminReport[]>([])
const reportsError = ref('')
const loading = ref(false)
const selectedStatus = ref<AdminReportStatus>('PENDING')
const currentPage = ref(1)
const pageSize = ref(PAGE_SIZE)
const total = ref(0)
const feedback = ref('')
const actionError = ref('')
const pendingReportId = ref<Id | null>(null)
const activeResolution = ref<ResolutionDraft | null>(null)
const resolutionReason = ref('')
const reasonError = ref('')

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize.value)))
const roleDescription = computed(() => role.value === 'admin' ? '你是管理员。' : role.value === 'moderator' ? '你是版主。' : '')
const roleSummary = computed(() => {
  if (role.value === 'admin') return '管理员可以按服务器返回的权限处理举报；处理理由会进入社区审核记录。'
  const count = governance.value?.moderatedSectionIds.length || 0
  return `你可以审核 ${count} 个授权分区及其父线程范围内的举报；看不到范围外内容。`
})

let lifecycle = 0
let disposed = false
let reportsRequestSeq = 0
let activeSession: SessionSnapshot = { token: '', generation: 0 }

function authStoreOrNull() {
  try { return useAuthStore() } catch (_) { return null }
}

function captureSession(): SessionSnapshot {
  const store = authStoreOrNull()
  return { token: getStoredAccessToken(), generation: store?.getAuthGeneration() ?? 0 }
}

function sessionCurrent(snapshot: SessionSnapshot, run: number, requestSeq?: number): boolean {
  if (disposed || run !== lifecycle || (requestSeq !== undefined && requestSeq !== reportsRequestSeq)) return false
  if (getStoredAccessToken() !== snapshot.token) return false
  const store = authStoreOrNull()
  return !store || (store.token === snapshot.token && store.isAuthGenerationCurrent(snapshot.generation))
}

function errorStatus(error: unknown): number | undefined {
  const raw = (error as { response?: { status?: unknown } } | null)?.response?.status
  const status = Number(raw)
  return Number.isFinite(status) ? status : undefined
}

function clearReportList(): void { reports.value = []; total.value = 0 }
function enterDenied(message: string): void {
  clearReportList()
  adminState.value = 'denied'
  accessError.value = message
  reportsError.value = ''
  role.value = null
  governance.value = null
  activeResolution.value = null
  resolutionReason.value = ''
  reasonError.value = ''
  feedback.value = ''
  actionError.value = ''
}
function ensureCurrentSession(snapshot: SessionSnapshot, run: number): boolean {
  if (sessionCurrent(snapshot, run)) return true
  // A stale operation must not clear a newer account's verification or list.
  if (!disposed && run === lifecycle) {
    loading.value = false
    pendingReportId.value = null
    enterDenied('账号已变化，请重新验证审核权限。')
  }
  return false
}
function targetTypeLabel(value: string | null | undefined): string { const key = String(value || '').toUpperCase(); return targetTypeLabels[key] || String(value || '未知目标') }
function reasonLabel(value: string | null | undefined): string { const key = String(value || '').toUpperCase(); return reasonLabels[key] || String(value || '未说明') }
function statusLabel(value: string | null | undefined): string { const key = String(value || '').toUpperCase(); return statusLabels[key] || String(value || '未知状态') }
function actionLabel(action: AdminReportAction): string { return action === 'HIDE' ? '隐藏内容' : action === 'RESTORE' ? '恢复内容' : '驳回举报' }
function canResolve(report: AdminReport): boolean {
  return !report.pendingAction && (report.status === 'PENDING' || report.status === 'HIDDEN')
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '时间未知'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' }).format(date)
}

function hasId(value: Id | null | undefined): value is Id { return value !== null && value !== undefined && String(value).trim() !== '' }
function threadPath(report: AdminReport): string | null {
  const type = String(report.targetType || '').toUpperCase()
  if (type === 'THREAD' && hasId(report.targetId)) return `/threads/${encodeURIComponent(String(report.targetId))}`
  if (type === 'POST') {
    const threadId = report.threadId ?? report.targetThreadId
    if (hasId(threadId)) return `/threads/${encodeURIComponent(String(threadId))}#post-${encodeURIComponent(String(report.targetId))}`
  }
  return null
}

async function loadReports(run = lifecycle, snapshot = activeSession): Promise<boolean> {
  if (!ensureCurrentSession(snapshot, run)) return false
  const requestSeq = ++reportsRequestSeq
  loading.value = true
  reportsError.value = ''
  try {
    const result = await listAdminReports({ status: selectedStatus.value, page: currentPage.value, size: PAGE_SIZE })
    if (!ensureCurrentSession(snapshot, run) || requestSeq !== reportsRequestSeq) return false
    reports.value = result.items || []
    currentPage.value = Number(result.page) > 0 ? Number(result.page) : currentPage.value
    pageSize.value = Number(result.size) > 0 ? Number(result.size) : PAGE_SIZE
    total.value = Number(result.total) >= 0 ? Number(result.total) : 0
    return true
  } catch (error) {
    if (ensureCurrentSession(snapshot, run) && requestSeq === reportsRequestSeq) {
      if (errorStatus(error) === 403) {
        enterDenied('当前账号的审核权限已变化，请重新验证。')
      } else {
        clearReportList()
        reportsError.value = '举报列表加载失败，请重试。'
      }
    }
    return false
  } finally {
    if (sessionCurrent(snapshot, run, requestSeq)) loading.value = false
  }
}

async function verifyAccess(): Promise<void> {
  if (disposed) return
  const run = ++lifecycle
  reportsRequestSeq += 1
  const snapshot = captureSession()
  activeSession = snapshot
  pendingReportId.value = null
  feedback.value = ''
  actionError.value = ''
  reportsError.value = ''
  activeResolution.value = null
  resolutionReason.value = ''
  reasonError.value = ''
  clearReportList()
  currentPage.value = 1
  pageSize.value = PAGE_SIZE
  loading.value = false
  role.value = null
  governance.value = null
  adminState.value = 'checking'

  if (!ensureCurrentSession(snapshot, run)) return

  try {
    const me = await getGovernanceMe()
    if (!ensureCurrentSession(snapshot, run)) return
    governance.value = me
    if (!me.admin && me.moderatedSectionIds.length === 0) {
      enterDenied('当前账号没有可用的审核范围。')
      return
    }
    role.value = me.admin ? 'admin' : 'moderator'
    adminState.value = 'allowed'
    await loadReports(run, snapshot)
  } catch (error) {
    if (!ensureCurrentSession(snapshot, run)) return
    clearReportList()
    if (errorStatus(error) === 403) {
      enterDenied('当前账号的审核权限已变化，请重新验证。')
      return
    }
    adminState.value = 'error'
    accessError.value = '审核权限验证失败，请重试。'
  }
}

function refreshReports(): void {
  if (disposed || loading.value || pendingReportId.value !== null) return
  feedback.value = ''
  actionError.value = ''
  void loadReports(lifecycle, activeSession)
}

function submitFilters(): void {
  if (disposed || loading.value || pendingReportId.value !== null) return
  currentPage.value = 1
  activeResolution.value = null
  resolutionReason.value = ''
  reasonError.value = ''
  feedback.value = ''
  actionError.value = ''
  void loadReports(lifecycle, activeSession)
}

function goToPage(page: number): void {
  const nextPage = Math.min(Math.max(1, page), totalPages.value)
  if (disposed || loading.value || nextPage === currentPage.value || pendingReportId.value !== null) return
  currentPage.value = nextPage
  feedback.value = ''
  void loadReports(lifecycle, activeSession)
}

function openResolution(report: AdminReport, action: AdminReportAction): void {
  if (!canResolve(report) || pendingReportId.value !== null) return
  activeResolution.value = { id: report.id, action }
  resolutionReason.value = ''
  reasonError.value = ''
  actionError.value = ''
}

function cancelResolution(): void {
  if (pendingReportId.value !== null) return
  activeResolution.value = null
  resolutionReason.value = ''
  reasonError.value = ''
}

async function submitResolution(report: AdminReport): Promise<void> {
  const active = activeResolution.value
  if (!active || String(active.id) !== String(report.id) || pendingReportId.value !== null) return
  const run = lifecycle
  const snapshot = activeSession
  if (!ensureCurrentSession(snapshot, run)) return
  let reason: string
  try { reason = validateAdminReportReason(resolutionReason.value) } catch (error) {
    reasonError.value = error instanceof Error ? error.message : '请填写处理理由。'
    return
  }
  pendingReportId.value = report.id
  feedback.value = ''
  actionError.value = ''
  reasonError.value = ''
  try {
    const result = await resolveAdminReport(report.id, active.action, reason)
    if (!ensureCurrentSession(snapshot, run)) return
    const refreshed = await loadReports(run, snapshot)
    if (!ensureCurrentSession(snapshot, run)) return
    if (adminState.value === 'denied') return
    activeResolution.value = null
    resolutionReason.value = ''
    feedback.value = result?.pendingAction
      ? '已提交审核操作，等待聊天服务确认。'
      : refreshed ? `${actionLabel(active.action)}成功，列表已刷新。` : `${actionLabel(active.action)}成功，但列表刷新失败，请重试。`
  } catch (error) {
    if (ensureCurrentSession(snapshot, run)) {
      if (errorStatus(error) === 403) {
        enterDenied('当前账号的审核权限已变化，请重新验证。')
      } else {
        actionError.value = `${actionLabel(active.action)}失败，请重试。`
      }
    }
  } finally {
    if (sessionCurrent(snapshot, run) && String(pendingReportId.value) === String(report.id)) pendingReportId.value = null
  }
}

function onAuthStateChanged(event: Event): void {
  lifecycle += 1
  reportsRequestSeq += 1
  pendingReportId.value = null
  clearReportList()
  feedback.value = ''
  actionError.value = ''
  reportsError.value = ''
  activeResolution.value = null
  resolutionReason.value = ''
  reasonError.value = ''
  role.value = null
  governance.value = null
  const loggedIn = (event as CustomEvent<{ loggedIn?: boolean }>).detail?.loggedIn
  if (loggedIn === false) {
    adminState.value = 'denied'
    accessError.value = '请先登录后访问举报审核。'
    return
  }
  const boundary = lifecycle
  // App may replace this page for the same auth event. Let that render finish
  // before reloading an instance that is still mounted independently.
  void Promise.resolve().then(() => nextTick()).then(() => {
    if (!disposed && boundary === lifecycle) void verifyAccess()
  })
}

onMounted(() => {
  window.addEventListener('auth-state-changed', onAuthStateChanged)
  void verifyAccess()
})

onBeforeUnmount(() => {
  disposed = true
  lifecycle += 1
  reportsRequestSeq += 1
  pendingReportId.value = null
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
})
</script>

<style scoped>
.admin-heading { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; margin-bottom: 20px; }
.admin-kicker { margin-bottom: 7px; color: var(--ui-accent); font-size: .75rem; font-weight: 700; }
.admin-description { max-width: 70ch; }
.admin-refresh { flex: none; }
.admin-scope-note { margin-bottom: 12px; padding: 11px 14px; border: 1px solid var(--ui-border); border-radius: 8px; color: var(--ui-muted); background: color-mix(in srgb, var(--ui-subtle) 46%, var(--ui-surface)); font-size: .8125rem; line-height: 1.55; }
.admin-feedback { margin-bottom: 12px; padding: 11px 14px; border: 1px solid #86efac; border-radius: 8px; color: #166534; background: #f0fdf4; font-size: .8125rem; line-height: 1.55; }
.dark .admin-feedback { border-color: #166534; color: #bbf7d0; background: #052e16; }
.admin-feedback-error { margin-bottom: 12px; }
.admin-record-panel { overflow: hidden; }
.admin-filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; padding: 14px 16px; border-bottom: 1px solid var(--ui-border); background: color-mix(in srgb, var(--ui-subtle) 40%, var(--ui-surface)); }
.admin-filter-label { display: grid; gap: 2px; margin-right: auto; }
.admin-filter-label label { color: var(--ui-ink); font-size: .8125rem; font-weight: 700; }
.admin-filter-label span { color: var(--ui-muted); font-size: .7rem; }
.admin-filter-select { width: auto; min-width: 150px; min-height: 38px; font-size: .8125rem; }
.admin-filter-submit { min-height: 38px; }
.admin-record-list { min-width: 0; }
.admin-record-row { min-width: 0; padding: 20px 18px; border-bottom: 1px solid var(--ui-border); }
.admin-record-row:last-child { border-bottom: 0; }
.admin-record-meta { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; color: var(--ui-muted); font-size: .75rem; }
.admin-record-details { display: flex; flex-wrap: wrap; gap: 8px 16px; color: var(--ui-ink); font-size: .8125rem; line-height: 1.5; }
.admin-record-details span:not(:first-child), .admin-record-details time { color: var(--ui-muted); }
.admin-record-detail { color: var(--ui-ink); font-size: .875rem; line-height: 1.65; overflow-wrap: anywhere; }
.admin-record-resolution { color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; overflow-wrap: anywhere; }
.admin-chat-evidence { max-width: 80ch; padding: 10px 12px; border: 1px solid var(--ui-border); border-radius: 8px; color: var(--ui-ink); background: color-mix(in srgb, var(--ui-subtle) 48%, var(--ui-surface)); font-size: .8125rem; line-height: 1.6; white-space: pre-wrap; overflow-wrap: anywhere; }
.admin-record-links { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; color: var(--ui-muted); font-size: .75rem; }
.admin-record-actions { display: flex; flex: none; flex-wrap: wrap; gap: 8px; padding-top: 2px; }
.admin-resolution-form { display: grid; gap: 10px; margin-top: 16px; padding: 14px; border: 1px solid var(--ui-border); border-radius: 8px; background: color-mix(in srgb, var(--ui-subtle) 52%, var(--ui-surface)); }
.admin-resolution-form label { color: var(--ui-ink); font-size: .8125rem; font-weight: 700; }
.admin-resolution-form textarea { min-height: 96px; }
@media (max-width: 720px) {
  .admin-heading { align-items: flex-start; }
  .admin-filter-label { width: 100%; margin-right: 0; }
  .admin-filter-select { flex: 1 1 180px; }
  .admin-filter-submit { flex: 0 0 auto; }
  .admin-record-row { padding: 18px 14px; }
  .admin-record-actions { padding-top: 12px; border-top: 1px solid var(--ui-border); }
}
@media (max-width: 460px) {
  .admin-heading { display: block; }
  .admin-refresh { width: 44px; margin-top: 12px; margin-left: auto; }
  .admin-filter-select, .admin-filter-submit { flex: 1 1 100%; width: 100%; }
  .admin-record-actions > .ui-button, .admin-record-actions > .ui-button-primary { flex: 1 1 auto; }
}
</style>
