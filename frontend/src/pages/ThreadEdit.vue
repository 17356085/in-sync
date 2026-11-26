<script setup lang="ts">
import { THREAD_CONTENT_MAX_LENGTH } from '@/config/contentLimits'
import { isAxiosError } from 'axios'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getThread } from '@/api/threads'
import { updateThread } from '@/api/threadWrites'
import { isThreadWriteUnconfirmedError } from '@/api/threadWriteResponse'
import { uploadImage } from '@/api/uploads'
import { useAuthStore } from '@/stores/auth'
import { storeToRefs } from 'pinia'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'
import { beautifyMarkdown } from '@/composables/useMarkdownTools'
import { useSectionOptions } from '@/composables/useSectionOptions'
import MarkdownTextareaEditor from '@/components/MarkdownTextareaEditor.vue'
import ThreadTagField from '@/components/ThreadTagField.vue'
import UiIcon from '@/components/UiIcon.vue'
import type { Id } from '@/types'
import { parseThreadTags } from '@/utils/threadTags'

interface ThreadEditForm {
  sectionId: string
  title: string
  content: string
  tags: string
}

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const { token } = storeToRefs(authStore)

const loading = ref(false)
const submitting = ref(false)
const isUploading = ref(false)
const uploadProgress = ref(0)
const beautifying = ref(false)
const editorBusy = computed(() => submitting.value || isUploading.value || beautifying.value)
const error = ref('')
const threadLoadError = ref('')
const success = ref('')
const saveUnconfirmed = ref(false)
const { sections, sectionsLoading, sectionsError, loadSections } = useSectionOptions()
const form = ref<ThreadEditForm>({ sectionId: '', title: '', content: '', tags: '' })

interface AuthContextSnapshot {
  routeId: string
  token: string
  generation: number
}

let mounted = false
let loadSequence = 0
let submissionSequence = 0
let activeSubmissionId: number | null = null
let successTimer: ReturnType<typeof setTimeout> | null = null
let navigationTimer: ReturnType<typeof setTimeout> | null = null
let editorOperationSequence = 0
let activeUploadId: number | null = null
let activeBeautifyId: number | null = null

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

const threadId = computed<Id>(() => String(route.params.id || ''))

function emptyForm(): ThreadEditForm {
  return { sectionId: '', title: '', content: '', tags: '' }
}

function getAuthContextSnapshot(): AuthContextSnapshot {
  return {
    routeId: String(threadId.value || ''),
    token: token.value,
    generation: authStore.getAuthGeneration(),
  }
}

function isCurrentContext(context: AuthContextSnapshot): boolean {
  return mounted &&
    String(threadId.value || '') === context.routeId &&
    token.value === context.token &&
    authStore.isAuthGenerationCurrent(context.generation)
}

function isCurrentSubmission(submissionId: number, context: AuthContextSnapshot): boolean {
  return activeSubmissionId === submissionId && isCurrentContext(context)
}

function isCurrentUpload(uploadId: number, context: AuthContextSnapshot): boolean {
  return activeUploadId === uploadId && isCurrentContext(context)
}

function isCurrentBeautify(beautifyId: number, context: AuthContextSnapshot): boolean {
  return activeBeautifyId === beautifyId && isCurrentContext(context)
}

function clearSuccessTimer(): void {
  if (successTimer) {
    clearTimeout(successTimer)
    successTimer = null
  }
}

function clearNavigationTimer(): void {
  if (navigationTimer) {
    clearTimeout(navigationTimer)
    navigationTimer = null
  }
}

function showTransientSuccess(message: string): void {
  clearSuccessTimer()
  success.value = message
  successTimer = setTimeout(() => {
    successTimer = null
    if (mounted) success.value = ''
  }, 1500)
}

function invalidatePageContext(resetForm = true): void {
  loadSequence += 1
  submissionSequence += 1
  editorOperationSequence += 1
  activeSubmissionId = null
  activeUploadId = null
  activeBeautifyId = null
  submitting.value = false
  isUploading.value = false
  uploadProgress.value = 0
  beautifying.value = false
  clearSuccessTimer()
  clearNavigationTimer()
  error.value = ''
  success.value = ''
  threadLoadError.value = ''
  saveUnconfirmed.value = false
  if (resetForm) form.value = emptyForm()
}

async function loadThread(): Promise<void> {
  const requestId = ++loadSequence
  const context = getAuthContextSnapshot()
  loading.value = true
  error.value = ''
  threadLoadError.value = ''
  try {
    const thread = await getThread(context.routeId)
    if (!isCurrentContext(context) || requestId !== loadSequence) return
    threadLoadError.value = ''
    form.value = {
      sectionId: String(thread.sectionId || ''),
      title: thread.title || '',
      content: thread.content || thread.contentMd || '',
      tags: Array.isArray(thread.tags) ? thread.tags.join(' ') : '',
    }
  } catch (_) {
    if (isCurrentContext(context) && requestId === loadSequence) threadLoadError.value = '加载帖子失败，请重试'
  } finally {
    if (mounted && requestId === loadSequence) loading.value = false
  }
}

function retryThread(): void {
  void loadThread()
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
    const { url, path } = await uploadImage(file, uploadToken, (progress) => {
      if (isCurrentUpload(uploadId, context)) uploadProgress.value = progress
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

async function beautifyContent(): Promise<void> {
  if (!mounted || submitting.value || isUploading.value || beautifying.value) {
    if (mounted && (submitting.value || isUploading.value)) showTransientSuccess('请等待当前编辑操作完成')
    return
  }
  const context = getAuthContextSnapshot()
  const source = form.value.content
  const beautifyId = ++editorOperationSequence
  activeBeautifyId = beautifyId
  beautifying.value = true
  try {
    const content = await beautifyMarkdown(source)
    if (!isCurrentBeautify(beautifyId, context) || form.value.content !== source) return
    form.value.content = content
    showTransientSuccess('已美化内容')
  } catch (_) {
    if (isCurrentBeautify(beautifyId, context)) error.value = '美化失败'
  } finally {
    if (activeBeautifyId === beautifyId) {
      activeBeautifyId = null
      beautifying.value = false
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
  saveUnconfirmed.value = false
  clearSuccessTimer()
  clearNavigationTimer()
  if (form.value.content.length > THREAD_CONTENT_MAX_LENGTH) {
    error.value = `正文不能超过 ${THREAD_CONTENT_MAX_LENGTH} 字符`
    return
  }
  if (!form.value.title.trim() || !form.value.content.trim()) {
    error.value = '请填写标题和内容'
    return
  }
  const context = getAuthContextSnapshot()
  const submissionId = ++submissionSequence
  activeSubmissionId = submissionId
  const originalThreadId = context.routeId
  const sectionId = form.value.sectionId || undefined
  const tags = parseThreadTags(form.value.tags)
  submitting.value = true
  let navigationScheduled = false
  try {
    await updateThread(originalThreadId, {
      title: form.value.title,
      content: form.value.content,
      sectionId,
      tags,
    })
    try {
      // The write is durable even if this component has since left the page;
      // use the original id for public list/tag refreshes and guard local UI
      // state and navigation separately below.
      window.dispatchEvent(new CustomEvent('threads-updated', { detail: { reason: 'updated', threadId: originalThreadId, sectionId, tags } }))
      window.dispatchEvent(new CustomEvent('thread-tags-updated', { detail: { reason: 'updated', threadId: originalThreadId, sectionId, tags } }))
    } catch (_) {}
    if (!isCurrentSubmission(submissionId, context)) return
    showTransientSuccess('保存成功')
    navigationScheduled = true
    navigationTimer = setTimeout(() => {
      navigationTimer = null
      if (!isCurrentSubmission(submissionId, context)) return
      void Promise.resolve()
        .then(() => router.push(`/threads/${originalThreadId}`))
        .then((failure) => {
          if (!isCurrentSubmission(submissionId, context)) return
          if (failure) {
            clearSuccessTimer()
            success.value = ''
            error.value = '保存成功，但跳转失败，请重试'
          }
          activeSubmissionId = null
          submitting.value = false
        })
        .catch(() => {
          if (!isCurrentSubmission(submissionId, context)) return
          clearSuccessTimer()
          success.value = ''
          error.value = '保存成功，但跳转失败，请重试'
          activeSubmissionId = null
          submitting.value = false
        })
    }, 400)
  } catch (e: unknown) {
    if (isCurrentSubmission(submissionId, context)) {
      saveUnconfirmed.value = isThreadWriteUnconfirmedError(e)
      error.value = saveUnconfirmed.value
        ? '保存结果暂未确认，当前内容已保留。请先查看帖子核对。'
        : errorMessage(e, '保存失败')
    }
  } finally {
    if (activeSubmissionId === submissionId) {
      if (!navigationScheduled) {
        submitting.value = false
        activeSubmissionId = null
      }
    }
  }
}

function cancel(): void {
  invalidatePageContext(false)
  router.push('/my/threads')
}

function onAuthStateChanged(): void {
  if (!mounted) return
  invalidatePageContext()
  if (token.value) void loadThread()
}

function onRouteThreadChanged(): void {
  if (!mounted) return
  invalidatePageContext()
  void loadThread()
}

onMounted(() => {
  mounted = true
  window.addEventListener('auth-state-changed', onAuthStateChanged)
  watch(() => String(threadId.value || ''), onRouteThreadChanged)
  void Promise.all([loadSections(), loadThread()])
})

onUnmounted(() => {
  mounted = false
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
  invalidatePageContext(false)
  clearSuccessTimer()
  clearNavigationTimer()
})
</script>

<template>
  <div class="ui-page thread-write-page">
    <header
      class="ui-page-header thread-write-header"
    >
      <div class="thread-write-heading">
        <h1 class="ui-title">编辑帖子</h1>
      </div>
      <div class="thread-write-header-actions">
        <button type="button" class="ui-button thread-write-cancel" @click="cancel"><UiIcon name="back" />返回我的帖子</button>
        <button type="button" class="ui-button-primary thread-write-submit" :disabled="editorBusy" @click="submit">
          {{ submitting ? '保存中...' : saveUnconfirmed ? '再次保存' : '保存修改' }}
        </button>
      </div>
      <div class="thread-write-status thread-write-status--header" aria-live="polite">
        <span v-if="error" class="ui-error" role="alert">
          {{ error }}
          <router-link v-if="saveUnconfirmed" data-testid="unconfirmed-edit-link" :to="`/threads/${threadId}`" target="_blank" rel="noopener noreferrer">在新标签页查看帖子</router-link>
        </span>
        <span v-else-if="success" class="thread-write-success thread-write-success-wave" role="status"><UiIcon name="activity" /><span>{{ success }}</span></span>
      </div>
    </header>

    <section class="ui-panel thread-write-panel w-full" aria-label="编辑帖子">
      <div v-if="loading" class="thread-write-state ui-muted" role="status" aria-live="polite">
        <span class="thread-write-state-icon" aria-hidden="true">…</span>
        <span>正在加载帖子...</span>
      </div>
      <div v-else-if="threadLoadError" class="thread-write-state thread-write-state--error" role="alert" aria-live="assertive">
        <strong>暂时无法加载这篇帖子</strong>
        <p>{{ threadLoadError }}</p>
        <button type="button" class="ui-button" @click="retryThread"><UiIcon name="refresh" />重试</button>
      </div>
      <section v-else class="thread-write-content" aria-label="帖子正文">
        <div class="thread-write-editor">
          <div class="thread-write-field">
            <label for="thread-edit-title" class="thread-write-label">标题</label>
            <input id="thread-edit-title" v-model="form.title" :disabled="submitting" type="text" class="ui-field thread-title-input" placeholder="给这篇帖子一个清楚的标题" />
          </div>

          <div class="thread-write-field">
            <div class="thread-write-field-heading">
              <label for="thread-edit-content" class="thread-write-label">正文</label>
              <span class="ui-muted thread-write-hint">支持 Markdown，可直接粘贴图片或链接</span>
            </div>
            <MarkdownTextareaEditor
              id="thread-edit-content"
              v-model="form.content"
              :live="true"
              :max-length="THREAD_CONTENT_MAX_LENGTH"
              :uploading="isUploading"
              :upload-progress="uploadProgress"
              :upload-image="uploadThreadImage"
              :disabled="submitting"
              placeholder="从这里开始更新你的内容..."
            />
          </div>

          <fieldset class="thread-write-meta">
            <legend>帖子设置</legend>
            <div class="thread-write-meta-grid">
              <div class="thread-write-field">
                <label for="thread-edit-section" class="thread-write-label">分区</label>
                <select id="thread-edit-section" v-model="form.sectionId" :disabled="submitting || sectionsLoading" class="ui-field">
                  <option value="">保持原分区</option>
                  <option v-for="section in sections" :key="section.id" :value="section.id">{{ section.name }}</option>
                </select>
                <p v-if="sectionsLoading" class="ui-muted mt-1 text-xs" role="status" aria-live="polite">正在加载分区...</p>
                <div v-else-if="sectionsError" class="ui-error mt-2 flex flex-wrap items-center gap-2 text-sm" role="alert" aria-live="assertive">
                  <span>{{ sectionsError }}</span>
                  <button type="button" class="ui-button min-h-9 px-3 py-1 text-sm" @click="loadSections"><UiIcon name="refresh" />重试</button>
                </div>
                <p v-else-if="sections.length === 0" class="ui-muted mt-2 text-sm" role="status">暂无可用分区</p>
              </div>
              <div class="thread-write-field">
                <ThreadTagField id="thread-edit-tags" v-model="form.tags" :disabled="submitting" />
              </div>
            </div>
          </fieldset>

          <div class="thread-write-footer">
            <div class="thread-write-actions">
              <button type="button" class="ui-button" :disabled="editorBusy" @click="beautifyContent">{{ beautifying ? '美化中...' : '美化内容' }}</button>
              <button type="button" class="ui-button thread-write-inline-cancel" @click="cancel">取消</button>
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
  flex: 1;
}

.thread-write-header-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 0.5rem;
}

.thread-write-submit {
  min-height: 2.75rem;
  padding-inline: 1.25rem;
  white-space: nowrap;
}

.thread-write-cancel {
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

.thread-write-field-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.75rem;
}

.thread-write-hint {
  font-size: 0.75rem;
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
  display: grid;
  gap: 0.875rem;
  padding-top: 1.25rem;
  border-top: 1px solid var(--ui-border);
}

.thread-write-actions,
.thread-write-status {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.625rem;
}

.thread-write-status--header { flex-basis: 100%; min-width: 0; font-size: .875rem; }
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

.thread-write-status .ui-error a {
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

.thread-write-state {
  display: grid;
  justify-items: center;
  gap: 0.5rem;
  min-height: 14rem;
  padding: 3rem 1rem;
  text-align: center;
}

.thread-write-state--error {
  color: var(--ui-ink);
}

.thread-write-state--error p {
  margin: 0;
  color: var(--ui-muted);
  font-size: 0.875rem;
}

.thread-write-state-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 2rem;
  height: 2rem;
  border: 1px solid var(--ui-border);
  border-radius: 999px;
  color: var(--ui-accent);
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

  .thread-write-header-actions {
    gap: 0.375rem;
  }

  .thread-write-cancel {
    display: none;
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

  .thread-write-field-heading {
    align-items: flex-start;
    flex-direction: column;
    gap: 0.125rem;
  }

  .thread-write-inline-cancel {
    display: none;
  }
}
</style>
