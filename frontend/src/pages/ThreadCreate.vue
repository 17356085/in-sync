<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import type { WatchStopHandle } from 'vue'
import { createThread } from '@/api/threadWrites'
import { isThreadWriteUnconfirmedError } from '@/api/threadWriteResponse'
import { uploadImage } from '@/api/uploads'
import { useAuthStore } from '@/stores/auth'
import { storeToRefs } from 'pinia'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'
import { beautifyMarkdown, useDraft } from '@/composables/useMarkdownTools'
import { useSectionOptions } from '@/composables/useSectionOptions'
import MarkdownTextareaEditor from '@/components/MarkdownTextareaEditor.vue'
import ThreadTagField from '@/components/ThreadTagField.vue'
import UiIcon from '@/components/UiIcon.vue'
import type { Id } from '@/types'
import { THREAD_CONTENT_MAX_LENGTH } from '@/config/contentLimits'
import { parseThreadTags } from '@/utils/threadTags'

const submitting = ref(false)
const error = ref('')
const success = ref('')
const createdThreadId = ref<Id | null>(null)
const creationUnconfirmed = ref(false)
const authStore = useAuthStore()
const { isLoggedIn, token } = storeToRefs(authStore)
const { sections, sectionsLoading, sectionsError, loadSections } = useSectionOptions()

interface ThreadCreateForm {
  sectionId: string
  title: string
  content: string
  tags: string
}

function emptyForm(): ThreadCreateForm {
  return { sectionId: '', title: '', content: '', tags: '' }
}

const form = ref<ThreadCreateForm>(emptyForm())

const isUploading = ref(false)
const uploadProgress = ref(0)
const beautifying = ref(false)
const editorBusy = computed(() => submitting.value || isUploading.value || beautifying.value)

function messageFrom(value: unknown): string | undefined {
  if (typeof value !== 'object' || value === null || !('message' in value)) return undefined
  const message = value.message
  return typeof message === 'string' ? message : undefined
}

function errorMessage(error: unknown, fallback: string): string {
  if (isAxiosError(error)) {
    return messageFrom(error.response?.data) || error.message || fallback
  }
  if (typeof error === 'object' && error !== null) {
    const response = 'response' in error ? error.response : undefined
    if (typeof response === 'object' && response !== null && 'data' in response) {
      return messageFrom(response.data) || messageFrom(error) || fallback
    }
    return messageFrom(error) || fallback
  }
  return fallback
}

// 保留无归属的旧键 thread-draft-v1；新草稿使用带稳定账号后缀的键。
const DRAFT_KEY = 'thread-draft-v1'
const userIdentity = computed(() => {
  const currentUser = authStore.user
  const rawId = currentUser?.id ?? currentUser?.userId
  return rawId == null ? '' : String(rawId).trim()
})
const draftKey = computed(() => {
  if (!isLoggedIn.value) return `${DRAFT_KEY}:guest`
  // 登录态尚未补齐稳定用户 ID 时禁用本地读写，避免共享 pending 槽位。
  return userIdentity.value ? `${DRAFT_KEY}:${userIdentity.value}` : ''
})
const draftMessage = ref('')
const identityRefreshPending = ref(false)
const identityRefreshError = ref('')
// 通用草稿：面向整个 form 对象，防抖自动保存
const { draftHasData, saveDraft, flushAutoSave, restoreDraft, clearDraft, refreshDraft, startAutoSave, stopAutoSave } = useDraft(draftKey, {
  sourceRef: form,
  autoSaveMs: 800,
  serialize: (val) => JSON.stringify({
    sectionId: val?.sectionId || '',
    title: val?.title || '',
    content: val?.content || '',
    tags: val?.tags || '',
    savedAt: Date.now(),
  }),
  deserialize: (raw) => JSON.parse(raw),
  restoreMode: 'fill-empty',
})

let stopAuthWatch: WatchStopHandle | null = null
let draftMessageTimer: ReturnType<typeof setTimeout> | null = null
let mounted = false
let identityRefreshSequence = 0
let submissionSequence = 0
let activeSubmissionId: number | null = null
let editorOperationSequence = 0
let activeUploadId: number | null = null
let activeBeautifyId: number | null = null

interface AuthContextSnapshot {
  draftKey: string
  identity: string
  loggedIn: boolean
  token: string
}

function getAuthContextSnapshot(): AuthContextSnapshot {
  return {
    draftKey: draftKey.value,
    identity: userIdentity.value,
    loggedIn: isLoggedIn.value,
    token: token.value,
  }
}

function showDraftMessage(message: string): void {
  if (draftMessageTimer) clearTimeout(draftMessageTimer)
  draftMessage.value = message
  draftMessageTimer = setTimeout(() => {
    draftMessageTimer = null
    draftMessage.value = ''
  }, 1500)
}

function clearDraftMessageTimer(): void {
  if (draftMessageTimer) {
    clearTimeout(draftMessageTimer)
    draftMessageTimer = null
  }
}

function resetIdentityRefreshState(): void {
  identityRefreshSequence += 1
  identityRefreshPending.value = false
  identityRefreshError.value = ''
}

function isCurrentIdentityRefresh(requestToken: string, requestId: number): boolean {
  return mounted && identityRefreshSequence === requestId &&
    isLoggedIn.value && token.value === requestToken
}

async function retryAccountInfo(): Promise<void> {
  if (!mounted || !isLoggedIn.value || userIdentity.value || identityRefreshPending.value) return
  const requestToken = token.value
  if (!requestToken) return
  const requestId = ++identityRefreshSequence
  identityRefreshPending.value = true
  identityRefreshError.value = ''
  try {
    const refreshed = await authStore.refreshCurrentUser()
    if (!isCurrentIdentityRefresh(requestToken, requestId)) return
    if (!refreshed || !userIdentity.value) {
      identityRefreshError.value = '账号信息加载失败，请重试'
    }
  } catch (_) {
    if (isCurrentIdentityRefresh(requestToken, requestId)) {
      identityRefreshError.value = '账号信息加载失败，请重试'
    }
  } finally {
    if (isCurrentIdentityRefresh(requestToken, requestId)) identityRefreshPending.value = false
  }
}

function isCurrentSubmission(submissionId: number, context: AuthContextSnapshot): boolean {
  const current = getAuthContextSnapshot()
  return mounted && activeSubmissionId === submissionId &&
    current.draftKey === context.draftKey &&
    current.identity === context.identity &&
    current.loggedIn === context.loggedIn &&
    current.token === context.token
}

function isCurrentEditorContext(context: AuthContextSnapshot): boolean {
  const current = getAuthContextSnapshot()
  return mounted &&
    current.draftKey === context.draftKey &&
    current.identity === context.identity &&
    current.loggedIn === context.loggedIn &&
    current.token === context.token
}

function isCurrentUpload(uploadId: number, context: AuthContextSnapshot): boolean {
  return activeUploadId === uploadId && isCurrentEditorContext(context)
}

function isCurrentBeautify(beautifyId: number, context: AuthContextSnapshot): boolean {
  return activeBeautifyId === beautifyId && isCurrentEditorContext(context)
}

function restoreActiveDraft(): void {
  refreshDraft()
  if (draftHasData.value) {
    restoreDraft()
    showDraftMessage('已恢复草稿')
  }
}

function hasNonEmptyForm(): boolean {
  return Object.values(form.value).some((value) => String(value || '').trim() !== '')
}

function switchDraftContext({ preserveForm = false }: { preserveForm?: boolean } = {}): void {
  // Stop the old watcher before clearing the form; otherwise the reset itself
  // would be scheduled as the previous account's draft.
  stopAutoSave({ flush: true })
  resetIdentityRefreshState()
  activeSubmissionId = null
  submissionSequence += 1
  editorOperationSequence += 1
  activeUploadId = null
  activeBeautifyId = null
  submitting.value = false
  isUploading.value = false
  uploadProgress.value = 0
  beautifying.value = false
  if (!preserveForm) form.value = emptyForm()
  error.value = ''
  success.value = ''
  creationUnconfirmed.value = false
  createdThreadId.value = null
  clearDraftMessageTimer()
  draftMessage.value = ''
  restoreActiveDraft()
  if (preserveForm && hasNonEmptyForm()) saveDraft()
  startAutoSave()
}

function requestLogin(source = 'thread-create'): void {
  try {
    window.dispatchEvent(new CustomEvent('open-login-modal', { detail: { source } }))
  } catch (_) {}
}

async function uploadThreadImage(file: File): Promise<string> {
  if (!mounted || submitting.value || isUploading.value || beautifying.value) {
    if (mounted && (submitting.value || beautifying.value)) error.value = '请等待当前编辑操作完成'
    return ''
  }
  const uploadToken = token.value
  if (!hasRealToken(uploadToken)) {
    error.value = '请先登录后上传图片'
    return ''
  }
  if (uploadToken !== getStoredAccessToken()) {
    error.value = '登录状态已变化，请刷新后重试'
    return ''
  }
  const context = getAuthContextSnapshot()
  const uploadId = ++editorOperationSequence
  activeUploadId = uploadId
  try {
    isUploading.value = true
    uploadProgress.value = 0
    const { url, path } = await uploadImage(file, uploadToken, (p) => {
      if (isCurrentUpload(uploadId, context)) uploadProgress.value = p
    })
    if (!isCurrentUpload(uploadId, context)) return ''
    return String(url || path || '')
  } catch (e: unknown) {
    if (isCurrentUpload(uploadId, context)) error.value = errorMessage(e, '图片上传失败')
    return ''
  } finally {
    if (activeUploadId === uploadId) {
      activeUploadId = null
      isUploading.value = false
      uploadProgress.value = 0
    }
  }
}

async function submit(): Promise<void> {
  if (submitting.value) return
  if (isUploading.value || beautifying.value) {
    error.value = '请等待图片上传或内容美化完成'
    return
  }
  error.value = ''
  success.value = ''
  creationUnconfirmed.value = false
  createdThreadId.value = null
  if (isLoggedIn.value && !userIdentity.value) {
    error.value = '账号信息确认后才能发布，请先重试账号信息'
    return
  }
  if (!form.value.sectionId || !form.value.title || !form.value.content) {
    error.value = '请完整填写分区、标题与内容'
    return
  }
  if (form.value.content.length > THREAD_CONTENT_MAX_LENGTH) {
    error.value = `正文不能超过 ${THREAD_CONTENT_MAX_LENGTH} 字符`
    return
  }
  // 未登录或无令牌时阻止提交
  if (!isLoggedIn.value || !token.value) {
    error.value = '请先登录后再发帖'
    requestLogin()
    return
  }
  if (String(token.value).startsWith('mock-token-')) {
    error.value = '当前为模拟令牌，请退出并用真实账号登录'
    return
  }
  const submissionContext = getAuthContextSnapshot()
  const submissionId = ++submissionSequence
  activeSubmissionId = submissionId
  submitting.value = true
  try {
    const sectionId = form.value.sectionId
    const tags = parseThreadTags(form.value.tags)
    const payload = {
      sectionId,
      title: form.value.title,
      content: form.value.content,
      tags,
    }
    const created = await createThread(payload)
    try {
      window.dispatchEvent(new CustomEvent('threads-updated', { detail: { reason: 'created', threadId: created?.id, sectionId, tags } }))
      window.dispatchEvent(new CustomEvent('thread-tags-updated', { detail: { reason: 'created', threadId: created?.id, sectionId, tags } }))
    } catch (_) {}
    if (!isCurrentSubmission(submissionId, submissionContext)) return
    success.value = '发布成功'
    createdThreadId.value = created?.id ?? null
    // 发布成功后清除提交时账号的草稿。停掉 watcher 再清空表单，
    // 避免重置动作被自动保存成一个空草稿。
    stopAutoSave()
    clearDraft()
    form.value = emptyForm()
    startAutoSave()
  } catch (e: unknown) {
    if (!isCurrentSubmission(submissionId, submissionContext)) return
    creationUnconfirmed.value = isThreadWriteUnconfirmedError(e)
    error.value = creationUnconfirmed.value
      ? '发布结果暂未确认，当前内容已保留。请先核对我的帖子，避免重复发布。'
      : errorMessage(e, '发布失败，请稍后重试')
  } finally {
    if (activeSubmissionId === submissionId) {
      activeSubmissionId = null
      submitting.value = false
    }
  }
}

// 手动按钮：在页面上给予提示，但逻辑已由 composable 处理
function onSaveDraft(): void {
  if (editorBusy.value) {
    showDraftMessage('请等待当前编辑操作完成')
    return
  }
  if (isLoggedIn.value && !userIdentity.value) {
    showDraftMessage('账号信息尚未确认，当前输入不会保存为草稿，请稍后重试')
    return
  }
  showDraftMessage(saveDraft() ? '草稿已保存到本机浏览器' : '草稿保存失败，请稍后重试')
}

function onClearDraft(): void {
  clearDraft()
  showDraftMessage('已清除草稿')
}

function onLoginClick(): void {
  error.value = '请先登录后再发帖'
  requestLogin()
}

function flushDraftOnPageHide(): void {
  flushAutoSave()
}

// 标准化美化：调用通用 beautifyMarkdown
async function beautifyContent(): Promise<void> {
  if (!mounted || submitting.value || isUploading.value || beautifying.value) {
    if (mounted && (submitting.value || isUploading.value)) showDraftMessage('请等待当前编辑操作完成')
    return
  }
  const context = getAuthContextSnapshot()
  const source = form.value.content
  const beautifyId = ++editorOperationSequence
  activeBeautifyId = beautifyId
  beautifying.value = true
  try {
    const result = await beautifyMarkdown(source)
    if (!isCurrentBeautify(beautifyId, context) || form.value.content !== source) return
    form.value.content = result
    showDraftMessage('已美化内容')
  } catch (_) {
    if (isCurrentBeautify(beautifyId, context)) showDraftMessage('美化失败')
  } finally {
    if (activeBeautifyId === beautifyId) {
      activeBeautifyId = null
      beautifying.value = false
    }
  }
}

onMounted(() => {
  mounted = true
  loadSections()
  window.addEventListener('pagehide', flushDraftOnPageHide)
  // 草稿检测与自动恢复
  restoreActiveDraft()
  startAutoSave()
  stopAuthWatch = watch(
    () => getAuthContextSnapshot(),
    (next, previous) => {
      const identityChanged = next.draftKey !== previous.draftKey || next.loggedIn !== previous.loggedIn
      const tokenChanged = next.token !== previous.token
      const preservingIdentityHydration = next.token === previous.token &&
        previous.loggedIn && !previous.identity && !!next.identity
      if (identityChanged || tokenChanged) switchDraftContext({ preserveForm: preservingIdentityHydration })
    },
  )
})

onUnmounted(() => {
  mounted = false
  activeSubmissionId = null
  submissionSequence += 1
  editorOperationSequence += 1
  identityRefreshSequence += 1
  identityRefreshPending.value = false
  identityRefreshError.value = ''
  activeUploadId = null
  activeBeautifyId = null
  isUploading.value = false
  uploadProgress.value = 0
  beautifying.value = false
  if (stopAuthWatch) {
    stopAuthWatch()
    stopAuthWatch = null
  }
  window.removeEventListener('pagehide', flushDraftOnPageHide)
  stopAutoSave({ flush: true })
  clearDraftMessageTimer()
})

// 自动保存交由 composable 管理
</script>

<template>
  <div class="ui-page thread-write-page">
    <header
      class="ui-page-header thread-write-header"
    >
      <div class="thread-write-heading">
        <h1 class="ui-title">发帖</h1>
      </div>
      <div class="thread-write-status thread-write-status--header" aria-live="polite">
        <span v-if="error" class="ui-error" role="alert">
          {{ error }}
          <router-link v-if="creationUnconfirmed" data-testid="unconfirmed-create-link" to="/my/threads" target="_blank" rel="noopener noreferrer">在新标签页核对我的帖子</router-link>
        </span>
        <span v-else-if="success" class="thread-write-success thread-write-success-wave" role="status"><UiIcon name="activity" /><span>{{ success }}</span></span>
        <span v-else-if="draftMessage" class="ui-muted" role="status">{{ draftMessage }}</span>
        <router-link v-if="createdThreadId != null" :to="`/threads/${createdThreadId}`" class="thread-write-link">查看帖子</router-link>
      </div>
    </header>

    <section class="ui-panel thread-write-panel w-full" aria-label="新帖子">
      <div
        v-if="isLoggedIn && !userIdentity"
        data-testid="thread-create-identity-warning"
        class="thread-write-notice"
        role="status"
        aria-live="polite"
      >
        <span>账号信息正在加载，草稿暂时无法保存，请保持页面打开。</span>
        <button type="button" class="ui-button min-h-9 px-3 py-1 text-sm" :disabled="identityRefreshPending" @click="retryAccountInfo">
          <UiIcon name="refresh" />
          {{ identityRefreshPending ? '正在获取账号信息...' : '重试账号信息' }}
        </button>
        <span v-if="identityRefreshError" class="basis-full text-sm" role="alert" aria-live="assertive">{{ identityRefreshError }}</span>
      </div>

      <section class="thread-write-content" aria-label="帖子正文">
        <div class="thread-write-editor">
          <div class="thread-write-field">
            <label for="thread-create-title" class="thread-write-label">标题</label>
            <input id="thread-create-title" v-model="form.title" :disabled="submitting" type="text" class="ui-field thread-title-input" placeholder="给这篇帖子一个清楚的标题" />
          </div>

          <div class="thread-write-field">
            <label for="thread-create-content" class="thread-write-label">正文</label>
            <MarkdownTextareaEditor
              id="thread-create-content"
              v-model="form.content"
              :live="true"
              :max-length="THREAD_CONTENT_MAX_LENGTH"
              :uploading="isUploading"
              :upload-progress="uploadProgress"
              :upload-image="uploadThreadImage"
              :disabled="submitting"
              placeholder="从这里开始写下你的内容..."
            />
          </div>

          <fieldset class="thread-write-meta">
            <legend>帖子设置</legend>
            <div class="thread-write-meta-grid">
              <div class="thread-write-field">
                <label for="thread-create-section" class="thread-write-label">分区</label>
                <select id="thread-create-section" v-model="form.sectionId" :disabled="sectionsLoading || submitting" class="ui-field">
                  <option value="" disabled>请选择分区</option>
                  <option v-for="s in sections" :key="s.id" :value="s.id">{{ s.name }}</option>
                </select>
                <p v-if="sectionsLoading" class="ui-muted mt-1 text-xs" role="status" aria-live="polite">正在加载分区...</p>
                <div v-else-if="sectionsError" class="ui-error mt-2 flex flex-wrap items-center gap-2 text-sm" role="alert" aria-live="assertive">
                  <span>{{ sectionsError }}</span>
                  <button type="button" class="ui-button min-h-9 px-3 py-1 text-sm" @click="loadSections"><UiIcon name="refresh" />重试</button>
                </div>
                <p v-else-if="sections.length === 0" class="ui-muted mt-2 text-sm" role="status">暂无可用分区</p>
              </div>
              <div class="thread-write-field">
                <ThreadTagField id="thread-create-tags" v-model="form.tags" :disabled="submitting" />
              </div>
            </div>
          </fieldset>

          <div class="thread-write-footer">
            <div class="thread-write-footer-tools">
              <div class="thread-write-actions">
                <button type="button" class="ui-icon-button" aria-label="保存到本机" title="保存到本机" :disabled="editorBusy" @click="onSaveDraft"><UiIcon name="copy" /><span class="sr-only">保存到本机</span></button>
                <button type="button" class="ui-button" :disabled="editorBusy" @click="beautifyContent">{{ beautifying ? '美化中...' : '美化内容' }}</button>
                <button v-if="draftHasData" type="button" class="ui-icon-button text-[var(--ui-danger)] hover:bg-[var(--ui-danger-soft)]" aria-label="清除草稿" title="清除草稿" @click="onClearDraft"><UiIcon name="trash" /><span class="sr-only">清除草稿</span></button>
              </div>
              <div v-if="!isLoggedIn" class="thread-write-login ui-muted">
                <span>请先登录后再发帖</span>
                <button type="button" class="ui-button" @click="onLoginClick">立即登录</button>
              </div>
            </div>
            <div class="thread-write-submit-row">
              <button type="button" :disabled="editorBusy" class="ui-button-primary thread-write-submit" @click="submit">
                <UiIcon name="send" />
                {{ submitting ? '发布中...' : creationUnconfirmed ? '再次发布' : '发布' }}
              </button>
            </div>
          </div>
        </div>
      </section>
    </section>
  </div>
</template>

<style scoped>
.thread-write-page {
  padding-bottom: 2rem;
}

.thread-write-header {
  position: sticky;
  top: calc(56px + env(safe-area-inset-top));
  z-index: var(--ui-z-floating);
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  align-items: center;
  gap: 0.5rem;
  margin-bottom: 0.625rem;
  padding: 0.375rem 0;
  background: var(--ui-bg);
}

@media (min-width: 1024px) {
  .thread-write-header { top: 76px; }
}

.thread-write-heading {
  min-width: 0;
}

.thread-write-submit {
  min-height: 2.75rem;
  padding-inline: 1.25rem;
  white-space: nowrap;
}

.thread-write-panel {
  padding: clamp(0.875rem, 1.5vw, 1.75rem);
}

.thread-write-editor {
  display: grid;
  gap: 1rem;
}

.thread-write-field {
  min-width: 0;
}

.thread-write-label {
  display: block;
  margin-bottom: 0.5rem;
  color: var(--ui-ink);
  font-size: 0.875rem;
  font-weight: 650;
}

.thread-title-input {
  min-height: 3.25rem;
  padding-inline: 1rem;
  font-size: 1.0625rem;
  font-weight: 550;
}

.thread-write-meta {
  min-width: 0;
  margin: 0;
  padding: 1rem 0 0;
  border: 0;
  border-top: 1px solid var(--ui-border);
}

.thread-write-meta legend {
  margin-bottom: 0.75rem;
  padding: 0;
  color: var(--ui-ink);
  font-size: 0.875rem;
  font-weight: 650;
}

.thread-write-meta-grid {
  display: grid;
  gap: 1rem;
}

.thread-write-footer {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.875rem 1rem;
  padding-top: 1.25rem;
  border-top: 1px solid var(--ui-border);
}

.thread-write-footer-tools {
  display: flex;
  flex: 1 1 auto;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 0.875rem 1rem;
}

.thread-write-submit-row {
  display: flex;
  justify-content: flex-end;
  margin-inline-start: auto;
}

.thread-write-actions,
.thread-write-login,
.thread-write-status {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.625rem;
}

.thread-write-actions {
  gap: 0.5rem;
}

.thread-write-login {
  justify-content: space-between;
  font-size: 0.875rem;
}

.thread-write-status--header { grid-column: 1 / -1; min-width: 0; font-size: .875rem; }
.thread-write-status--header:empty { display: none; }

.thread-write-status .ui-error {
  padding: 0;
  border: 0;
  background: transparent;
  color: #9f1239;
}

.dark .thread-write-status .ui-error {
  color: #fecdd3;
}

.thread-write-status .ui-error a,
.thread-write-link {
  color: var(--ui-accent);
  text-decoration: underline;
  text-underline-offset: 0.15em;
}

.thread-write-success {
  display: inline-flex;
  align-items: center;
  gap: 0.375rem;
  color: var(--ui-accent);
  font-size: 0.875rem;
  font-weight: 600;
}

.thread-write-success-wave > svg {
  width: 1rem;
  height: 1rem;
  animation: thread-write-success-wave 650ms ease-out both;
}

@keyframes thread-write-success-wave {
  0% { transform: scale(0.78); opacity: 0.45; }
  55% { transform: scale(1.16); opacity: 1; }
  100% { transform: scale(1); opacity: 1; }
}

@media (prefers-reduced-motion: reduce) {
  .thread-write-success-wave > svg { animation: none; }
}

.thread-write-notice {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.625rem;
  margin-bottom: 1.5rem;
  padding: 0.75rem 1rem;
  border: 1px solid color-mix(in srgb, var(--ui-accent) 28%, var(--ui-border));
  border-radius: 0.75rem;
  background: var(--ui-accent-soft);
  color: var(--ui-ink);
  font-size: 0.875rem;
}

@media (min-width: 720px) {
  .thread-write-meta-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 639px) {
  .thread-write-page {
    padding-bottom: 1rem;
  }

  .thread-write-header {
    align-items: center;
    padding-inline: 0;
  }

  .thread-write-submit {
    min-height: 3rem;
  }

  .thread-write-panel {
    border-inline: 0;
    border-radius: 0;
    padding-inline: 0;
    background: transparent;
  }

  .thread-write-footer-tools {
    align-items: flex-start;
    flex-direction: column;
  }

  .thread-write-notice {
    margin-bottom: 1.25rem;
    padding: 0.75rem;
  }

  .thread-write-login {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
