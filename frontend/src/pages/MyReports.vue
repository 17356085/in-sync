<template>
  <section class="ui-page my-reports">
    <header class="ui-page-header">
      <div>
        <p class="my-reports__eyebrow">账户记录</p>
        <h1 class="ui-title">我的举报</h1>
        <p class="ui-description max-w-2xl">查看你提交的举报及处理结果。</p>
      </div>
      <button type="button" class="ui-button shrink-0" :disabled="loading" @click="refreshReports">
        <svg class="my-reports__button-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true"><path d="M19 8a7 7 0 0 0-12.2-1.9L5 8M5 8V4m0 4h4M5 16a7 7 0 0 0 12.2 1.9L19 16m0 0v4m0-4h-4" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" /></svg>
        刷新列表
      </button>
    </header>

    <section v-if="loading" class="ui-panel ui-empty" role="status" aria-live="polite">
      正在加载举报记录...
    </section>

    <section v-else-if="error" class="ui-error" role="alert" aria-live="assertive">
      <h2>举报记录加载失败</h2>
      <p class="mt-2">{{ error }}</p>
      <button type="button" class="ui-button mt-4" @click="refreshReports">重试</button>
    </section>

    <section v-else-if="reports.length === 0" class="ui-panel ui-empty" role="status" aria-live="polite">
      <h2>暂无举报记录</h2>
      <p>你提交的举报会显示在这里。</p>
    </section>

    <section v-else class="ui-panel my-reports__panel overflow-hidden">
      <ul>
        <li v-for="report in reports" :key="String(report.id)" class="ui-list-row">
          <div class="my-reports__row">
            <div class="flex flex-wrap items-center gap-2 text-xs text-[var(--ui-muted)]">
              <span class="ui-tag">{{ targetTypeLabel(report.targetType) }}</span>
              <span class="ui-tag" :class="{ 'my-reports__status--pending': String(report.status).toUpperCase() === 'PENDING' }">{{ statusLabel(report.status) }}</span>
              <span>举报编号 #{{ report.id }}</span>
            </div>
            <div class="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-[var(--ui-ink)]">
              <span>原因：{{ reasonLabel(report.reason) }}</span>
              <time class="text-[var(--ui-muted)]" :datetime="report.createdAt">提交于 {{ formatDate(report.createdAt) }}</time>
            </div>
            <div class="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-[var(--ui-muted)]">
              <span>目标 #{{ report.targetId }}</span>
              <time v-if="report.resolvedAt" :datetime="report.resolvedAt">处理于 {{ formatDate(report.resolvedAt) }}</time>
            </div>
          </div>
        </li>
      </ul>

      <nav v-if="totalPages > 1" class="flex flex-col gap-3 border-t border-[var(--ui-border)] px-4 py-4 text-sm sm:flex-row sm:items-center sm:justify-between" aria-label="我的举报分页">
        <span class="text-[var(--ui-muted)]">共 {{ total }} 条举报</span>
        <div class="ui-pagination-controls">
          <button type="button" class="ui-button" :disabled="loading || currentPage <= 1" @click="goToPage(currentPage - 1)">上一页</button>
          <span class="ui-page-position ui-muted">第 {{ currentPage }} / {{ totalPages }} 页</span>
          <button type="button" class="ui-button" :disabled="loading || currentPage >= totalPages" @click="goToPage(currentPage + 1)">下一页</button>
        </div>
      </nav>
    </section>
  </section>
</template>

<style scoped>
.my-reports__eyebrow { margin-bottom: 2px; color: var(--ui-accent); font-size: .75rem; font-weight: 700; letter-spacing: .08em; }
.my-reports__button-icon { width: 17px; height: 17px; flex: 0 0 auto; }
.my-reports__panel .ui-list-row { padding-block: 18px; }
.my-reports__row { display: grid; gap: 10px; }
.my-reports__status--pending { color: var(--ui-accent); background: var(--ui-accent-soft); }
</style>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { listMyReports, type MyReport } from '@/api/reports'
import { useAuthStore } from '@/stores/auth'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'

const PAGE_SIZE = 20
const targetTypeLabels: Record<string, string> = {
  THREAD: '帖子',
  POST: '评论',
  CHAT_MESSAGE: '聊天消息',
}
const reasonLabels: Record<string, string> = {
  SPAM: '垃圾内容',
  HARASSMENT: '骚扰或辱骂',
  OTHER: '其他',
}
const statusLabels: Record<string, string> = {
  PENDING: '待处理',
  DISMISSED: '已驳回',
  HIDDEN: '已隐藏',
  RESTORED: '已恢复',
}

interface SessionSnapshot {
  token: string
  generation: number
}

const authStore = useAuthStore()
const reports = ref<MyReport[]>([])
const loading = ref(false)
const error = ref('')
const currentPage = ref(1)
const pageSize = ref(PAGE_SIZE)
const total = ref(0)
const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize.value)))

let lifecycle = 0
let requestSeq = 0
let disposed = false

function captureSession(): SessionSnapshot {
  return {
    token: getStoredAccessToken(),
    generation: authStore.getAuthGeneration(),
  }
}

function sessionCurrent(snapshot: SessionSnapshot, run: number, sequence?: number): boolean {
  if (disposed || run !== lifecycle || (sequence !== undefined && sequence !== requestSeq)) return false
  if (getStoredAccessToken() !== snapshot.token) return false
  return String(authStore.token || '') === snapshot.token
    && authStore.isAuthGenerationCurrent(snapshot.generation)
}

function resetList(): void {
  reports.value = []
  total.value = 0
  currentPage.value = 1
  pageSize.value = PAGE_SIZE
}

function targetTypeLabel(value: string | null | undefined): string {
  const key = String(value || '').toUpperCase()
  return targetTypeLabels[key] || String(value || '未知目标')
}

function reasonLabel(value: string | null | undefined): string {
  const key = String(value || '').toUpperCase()
  return reasonLabels[key] || String(value || '未说明')
}

function statusLabel(value: string | null | undefined): string {
  const key = String(value || '').toUpperCase()
  return statusLabels[key] || String(value || '未知状态')
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '时间未知'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date)
}

async function loadReports(page = currentPage.value): Promise<void> {
  const run = lifecycle
  const snapshot = captureSession()
  if (!hasRealToken(snapshot.token)) {
    resetList()
    error.value = '请登录后再查看我的举报。'
    return
  }
  if (!sessionCurrent(snapshot, run)) return

  const sequence = ++requestSeq
  loading.value = true
  error.value = ''
  try {
    const result = await listMyReports({ page, size: PAGE_SIZE })
    if (!sessionCurrent(snapshot, run, sequence)) return
    reports.value = result.items || []
    currentPage.value = Number(result.page) > 0 ? Number(result.page) : page
    pageSize.value = Number(result.size) > 0 ? Number(result.size) : PAGE_SIZE
    total.value = Number(result.total) >= 0 ? Number(result.total) : 0
  } catch (_) {
    if (!sessionCurrent(snapshot, run, sequence)) return
    resetList()
    error.value = '举报记录加载失败，请重试。'
  } finally {
    if (sessionCurrent(snapshot, run, sequence)) loading.value = false
  }
}

function refreshReports(): void {
  if (loading.value || disposed) return
  void loadReports(currentPage.value)
}

function goToPage(page: number): void {
  const target = Math.min(Math.max(1, page), totalPages.value)
  if (target === currentPage.value || loading.value) return
  currentPage.value = target
  void loadReports(target)
}

function onAuthStateChanged(): void {
  lifecycle += 1
  requestSeq += 1
  resetList()
  error.value = ''
  loading.value = false
  void loadReports()
}

onMounted(() => {
  window.addEventListener('auth-state-changed', onAuthStateChanged)
  void loadReports()
})

onBeforeUnmount(() => {
  disposed = true
  lifecycle += 1
  requestSeq += 1
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
})
</script>
