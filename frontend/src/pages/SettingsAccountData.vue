<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import {
  getChatAccountExport,
  getNotificationsAccountExport,
  getVerifiedAccountContacts,
  requestAccountExportCode,
  submitAccountExport,
  type AccountCodeChannel,
  type AccountExportProof,
} from '@/api/accountData'
import SettingsAccountClosure from '@/pages/settings/SettingsAccountClosure.vue'
import { useAuthStore, type AuthOperationContext } from '@/stores/auth'
import type { ApiError } from '@/types'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'

type ProofMethod = 'password' | AccountCodeChannel
type ExportStage = 'identity' | 'services'

interface AuthBoundOperation {
  context: AuthOperationContext
  token: string
  sequence: number
}

const authStore = useAuthStore()
const method = ref<ProofMethod>('password')
const currentPassword = ref('')
const verificationCode = ref('')
const verifiedEmail = ref<string | null>(null)
const verifiedPhone = ref<string | null>(null)
const destination = computed(() => method.value === 'email' ? verifiedEmail.value : verifiedPhone.value)
const codeLabel = computed(() => method.value === 'email' ? '邮箱验证码' : '短信验证码')
const contactsLoading = ref(true)
const contactsLoadError = ref('')
const codeSent = ref(false)
const cooldown = ref(0)
const submitting = ref(false)
const error = ref('')
const message = ref('')
const messageIsError = ref(false)

let cooldownTimer: ReturnType<typeof setInterval> | null = null
let operationSequence = 0
let disposed = false

function clearCooldown(): void {
  if (cooldownTimer !== null) {
    clearInterval(cooldownTimer)
    cooldownTimer = null
  }
  cooldown.value = 0
}

function startCooldown(): void {
  clearCooldown()
  cooldown.value = 60
  cooldownTimer = setInterval(() => {
    if (cooldown.value <= 1) {
      clearCooldown()
      return
    }
    cooldown.value -= 1
  }, 1000)
}

function setFeedback(nextMessage: string, isError = false): void {
  message.value = nextMessage
  messageIsError.value = isError
}

function beginOperation(): AuthBoundOperation | null {
  const token = String(authStore.token || '').trim()
  if (!hasRealToken(token) || token !== getStoredAccessToken()) return null
  const context = authStore.captureAuthOperationContext()
  if (!authStore.isAuthOperationContextCurrent(context)) return null
  return { context, token, sequence: ++operationSequence }
}

function isCurrent(operation: AuthBoundOperation): boolean {
  return !disposed
    && operation.sequence === operationSequence
    && authStore.isAuthOperationContextCurrent(operation.context)
}

function statusOf(apiError: unknown): number | undefined {
  const status = (apiError as ApiError | null | undefined)?.response?.status
  return typeof status === 'number' ? status : undefined
}

function apiMessage(apiError: unknown): string {
  const response = (apiError as ApiError | null | undefined)?.response as { data?: unknown } | undefined
  const data = response?.data
  if (typeof data === 'string') {
    const normalized = data.trim()
    if (normalized && !normalized.startsWith('<') && normalized.length <= 240) return normalized
  }
  if (typeof data === 'object' && data !== null && !Array.isArray(data)) {
    const record = data as { message?: unknown; detail?: unknown }
    if (typeof record.message === 'string' && record.message.trim()) return record.message.trim()
    if (typeof record.detail === 'string' && record.detail.trim()) return record.detail.trim()
  }
  const fallback = (apiError as { message?: unknown } | null | undefined)?.message
  return typeof fallback === 'string' && fallback.trim() ? fallback.trim() : ''
}

function exportErrorMessage(apiError: unknown, stage: ExportStage): string {
  const status = statusOf(apiError)
  if (status === 409) return '导出数据量过大，暂时无法生成文件，请稍后重试。'
  if (status === 429) return '请求过于频繁，请稍后再试。'
  if (status === 401 || status === 403) return '登录状态已变化，请刷新页面后重试。'
  if (status === 400 && stage === 'identity') return '身份验证失败，请检查凭据后重试。'
  if (stage === 'services') return '聊天或通知服务暂时不可用，未生成文件，请稍后重试。'
  return apiMessage(apiError) || '账户导出失败，请稍后重试。'
}

function normalizeJsonDocument(value: string, label: string): unknown {
  const normalized = value.trim()
  if (!normalized) throw new Error(`${label}导出响应为空，请稍后重试`)
  try {
    return JSON.parse(normalized)
  } catch {
    throw new Error(`${label}导出响应格式错误，请稍后重试`)
  }
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function hasOwn(value: Record<string, unknown>, key: string): boolean {
  return Object.prototype.hasOwnProperty.call(value, key)
}

function composeExport(core: string, chat: string, notifications: string): string {
  const coreValue = normalizeJsonDocument(core, '账号数据服务')
  const chatValue = normalizeJsonDocument(chat, '聊天服务')
  const notificationValue = normalizeJsonDocument(notifications, '通知服务')
  if (!isObject(coreValue)
    || !hasOwn(coreValue, 'identity')
    || !isObject(coreValue.identity)
    || !hasOwn(coreValue, 'content')
    || !isObject(coreValue.content)) {
    throw new Error('账号数据服务导出响应缺少必要字段，请稍后重试')
  }
  if (!isObject(chatValue)
    || !hasOwn(chatValue, 'memberships')
    || !Array.isArray(chatValue.memberships)
    || !hasOwn(chatValue, 'sentMessages')
    || !Array.isArray(chatValue.sentMessages)) {
    throw new Error('聊天服务账户导出响应格式错误，请稍后重试')
  }
  if (!isObject(notificationValue)
    || !hasOwn(notificationValue, 'items')
    || !Array.isArray(notificationValue.items)) {
    throw new Error('通知服务账户导出响应格式错误，请稍后重试')
  }

  // Embed the original response text rather than serializing parsed values;
  // this keeps decimal IDs beyond Number.MAX_SAFE_INTEGER byte-for-byte intact.
  return `{"version":1,"generatedAt":${JSON.stringify(new Date().toISOString())},"core":${core},"chat":${chat},"notifications":${notifications}}`
}

function triggerDownload(content: string, operation: AuthBoundOperation): boolean {
  if (!isCurrent(operation)) return false
  if (typeof URL.createObjectURL !== 'function') throw new Error('当前浏览器不支持文件下载，请更换浏览器后重试。')

  // This is the first file allocation. Re-check ownership immediately before
  // it and again before the anchor click so a switched account cannot receive
  // an export from the previous account.
  if (!isCurrent(operation)) return false
  const blob = new Blob([content], { type: 'application/json;charset=utf-8' })
  if (!isCurrent(operation)) return false
  const objectUrl = URL.createObjectURL(blob)
  let downloadStarted = false
  try {
    if (!isCurrent(operation)) return false
    const anchor = document.createElement('a')
    anchor.href = objectUrl
    anchor.download = `insync-account-export-${new Date().toISOString().slice(0, 10)}.json`
    anchor.rel = 'noopener'
    document.body.appendChild(anchor)
    if (!isCurrent(operation)) {
      anchor.remove()
      return false
    }
    anchor.click()
    downloadStarted = true
    anchor.remove()
    return true
  } finally {
    if (downloadStarted) {
      window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1000)
    } else {
      URL.revokeObjectURL(objectUrl)
    }
  }
}

async function loadVerifiedContacts(): Promise<void> {
  const operation = beginOperation()
  if (!operation) {
    contactsLoading.value = false
    contactsLoadError.value = '登录状态已变化，请刷新页面后重试'
    return
  }

  contactsLoading.value = true
  contactsLoadError.value = ''
  try {
    const { email, phone } = await getVerifiedAccountContacts(operation.token)
    if (!isCurrent(operation)) return
    verifiedEmail.value = email
    verifiedPhone.value = phone ? `尾号 ${phone.slice(-4)} 的手机号` : null
    if (method.value !== 'password' && !destination.value) method.value = 'password'
  } catch (loadError: unknown) {
    if (!isCurrent(operation)) return
    contactsLoadError.value = apiMessage(loadError) || '已验证联系方式加载失败，请重试'
  } finally {
    if (isCurrent(operation)) contactsLoading.value = false
  }
}

function onMethodChanged(): void {
  error.value = ''
  setFeedback('')
  verificationCode.value = ''
  codeSent.value = false
  currentPassword.value = ''
  clearCooldown()
}

async function requestCode(): Promise<void> {
  const channel = method.value
  const recipient = destination.value
  if (channel === 'password' || submitting.value || contactsLoading.value || cooldown.value > 0 || !recipient) return

  error.value = ''
  setFeedback('')
  const operation = beginOperation()
  if (!operation) {
    error.value = '登录状态已变化，请刷新页面后重试'
    return
  }

  submitting.value = true
  try {
    await requestAccountExportCode(operation.token, channel)
    if (!isCurrent(operation)) return
    codeSent.value = true
    verificationCode.value = ''
    setFeedback(`验证码已发送至 ${recipient}，请在有效期内完成导出。`)
    startCooldown()
  } catch (requestError: unknown) {
    if (!isCurrent(operation)) return
    const status = statusOf(requestError)
    const fallback = status === 400
      ? '当前联系方式不可用于验证，请选择其他方式。'
      : status === 503
        ? '验证码服务暂不可用，请稍后再试。'
        : '验证码发送失败，请稍后再试。'
    error.value = apiMessage(requestError) || fallback
  } finally {
    if (isCurrent(operation)) submitting.value = false
  }
}

async function submitExport(): Promise<void> {
  if (submitting.value) return

  error.value = ''
  setFeedback('')
  let proof: AccountExportProof
  if (method.value === 'password') {
    if (!currentPassword.value) {
      error.value = '请输入当前密码'
      return
    }
    proof = { currentPassword: currentPassword.value }
  } else {
    if (!destination.value) {
      error.value = '当前联系方式不可用于验证，请选择其他方式。'
      return
    }
    if (!codeSent.value) {
      error.value = `请先发送${codeLabel.value}`
      return
    }
    const code = verificationCode.value.trim()
    const email = method.value === 'email'
    if (!(email ? /^\d{8}$/ : /^\d{4,10}$/).test(code)) {
      error.value = email ? '请输入 8 位数字验证码' : '请输入短信中的数字验证码'
      return
    }
    proof = email ? { emailCode: code } : { phoneCode: code }
  }

  const operation = beginOperation()
  if (!operation) {
    error.value = '登录状态已变化，请刷新页面后重试'
    return
  }

  submitting.value = true
  let stage: ExportStage = 'identity'
  try {
    const coreRequest = submitAccountExport(operation.token, proof)
    // Never keep a password or one-time code in reactive state after submit.
    currentPassword.value = ''
    verificationCode.value = ''
    const core = await coreRequest
    if (!isCurrent(operation)) return

    stage = 'services'
    const [chat, notifications] = await Promise.all([
      getChatAccountExport(operation.token),
      getNotificationsAccountExport(operation.token),
    ])
    if (!isCurrent(operation)) return

    const content = composeExport(core, chat, notifications)
    if (!isCurrent(operation)) return
    if (!triggerDownload(content, operation)) return
    if (!isCurrent(operation)) return

    codeSent.value = false
    clearCooldown()
    setFeedback('账户数据已开始下载。')
  } catch (exportError: unknown) {
    if (!isCurrent(operation)) return
    setFeedback(exportErrorMessage(exportError, stage), true)
  } finally {
    currentPassword.value = ''
    verificationCode.value = ''
    if (isCurrent(operation)) submitting.value = false
  }
}

function invalidateOperations(): void {
  disposed = true
  operationSequence += 1
  clearCooldown()
}

function resetForAuthChange(): void {
  operationSequence += 1
  clearCooldown()
  method.value = 'password'
  currentPassword.value = ''
  verificationCode.value = ''
  verifiedEmail.value = null
  verifiedPhone.value = null
  codeSent.value = false
  contactsLoading.value = true
  contactsLoadError.value = ''
  error.value = ''
  submitting.value = false
  setFeedback('')
  if (!disposed) void loadVerifiedContacts()
}

function onBeforeUnload(): void {
  invalidateOperations()
}

onMounted(() => {
  window.addEventListener('beforeunload', onBeforeUnload)
  void loadVerifiedContacts()
})

watch(() => String(authStore.token || ''), (nextToken, previousToken) => {
  if (nextToken === previousToken || disposed) return
  resetForAuthChange()
})

onBeforeRouteLeave(() => {
  invalidateOperations()
  return true
})

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', onBeforeUnload)
  invalidateOperations()
})
</script>

<template>
  <section class="ui-page settings-focused-page account-data-page">
    <div class="ui-panel settings-focused-panel">
      <header class="settings-route-heading">
        <div>
          <p class="settings-route-kicker">账户与隐私</p>
        <h1 class="ui-title">导出账户数据</h1>
        <p class="ui-description">下载属于你的 InSync 账户数据副本，并在本地保存。</p>
        </div>
      </header>

      <section aria-labelledby="settings-account-data-scope-title" class="settings-route-section">
        <div class="settings-section-heading">
          <div>
            <h2 id="settings-account-data-scope-title">导出范围</h2>
            <p>文件会合并三个服务返回的账户数据。</p>
          </div>
        </div>
        <ul class="settings-scope-list">
          <li>账号资料、本人帖子和评论、关系与收藏</li>
          <li>可见的本人已发消息、会话成员状态与聊天偏好</li>
          <li>发给本人的站内通知</li>
        </ul>
        <p class="settings-callout">只有三项服务都成功返回才会下载文件。任一服务出错都不会生成部分导出。</p>
      </section>

      <section aria-labelledby="settings-account-data-proof-title" class="settings-route-section settings-route-section-separated account-data-proof">
        <div class="settings-section-heading">
          <div>
            <h2 id="settings-account-data-proof-title">验证身份</h2>
            <p>请选择一种方式确认这是你的账户。凭据只用于本次导出。</p>
          </div>
          <span class="settings-sensitive-badge">敏感操作</span>
        </div>

        <fieldset :disabled="submitting" class="space-y-3">
          <legend class="sr-only">身份验证方式</legend>
          <label class="settings-proof-option">
            <input v-model="method" type="radio" name="account-data-proof" value="password" class="mt-1" @change="onMethodChanged" />
            <span>
              <span class="block text-sm font-medium">当前密码</span>
              <span class="ui-muted block text-xs">适用于设置了密码的账户。</span>
            </span>
          </label>

          <label class="settings-proof-option" :class="!verifiedEmail ? 'settings-proof-disabled' : ''">
            <input v-model="method" type="radio" name="account-data-proof" value="email" :disabled="contactsLoading || !verifiedEmail" class="mt-1" @change="onMethodChanged" />
            <span>
              <span class="block text-sm font-medium">已验证邮箱</span>
              <span v-if="contactsLoading" class="ui-muted block text-xs">正在检查可用邮箱…</span>
              <span v-else-if="verifiedEmail" class="ui-muted block break-all text-xs">验证码将发送至 {{ verifiedEmail }}</span>
              <span v-else class="ui-muted block text-xs">当前没有可用的已验证邮箱，请先验证找回邮箱。</span>
            </span>
          </label>
          <label v-if="verifiedPhone" class="settings-proof-option">
            <input v-model="method" type="radio" name="account-data-proof" value="phone" :disabled="contactsLoading" class="mt-1" @change="onMethodChanged" />
            <span>
              <span class="block text-sm font-medium">已验证手机号</span>
              <span class="ui-muted block text-xs">{{ verifiedPhone }}</span>
            </span>
          </label>
        </fieldset>

        <div v-if="contactsLoadError" class="ui-error flex flex-wrap items-center justify-between gap-3 text-sm" role="alert">
          <span>{{ contactsLoadError }}</span>
          <button type="button" class="ui-button px-3 py-1.5 text-xs" :disabled="submitting" @click="loadVerifiedContacts">重试</button>
        </div>

        <form class="settings-form-stack" @submit.prevent="submitExport">
          <div v-if="method === 'password'">
            <label for="settings-account-data-current-password" class="settings-field-label">当前密码</label>
            <input
              id="settings-account-data-current-password"
              v-model="currentPassword"
              type="password"
              autocomplete="current-password"
              class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            />
          </div>

          <template v-else>
            <div class="flex flex-wrap items-center justify-between gap-3">
              <button id="settings-account-data-request-code" type="button" class="ui-button" :disabled="submitting || contactsLoading || !destination || cooldown > 0" @click="requestCode">
                {{ cooldown > 0 ? `${cooldown} 秒后可重试` : (codeSent ? '重新发送验证码' : '发送验证码') }}
              </button>
            </div>
            <div v-if="codeSent">
              <label :for="`settings-account-data-${method}-code`" class="settings-field-label">{{ codeLabel }}</label>
              <input
                :id="`settings-account-data-${method}-code`"
                v-model.trim="verificationCode"
                type="text"
                inputmode="numeric"
                autocomplete="one-time-code"
                :maxlength="method === 'email' ? 8 : 10"
                :pattern="method === 'email' ? '[0-9]{8}' : '[0-9]{4,10}'"
                class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
              />
            </div>
          </template>

          <p v-if="error" role="alert" aria-live="assertive" class="text-sm text-red-600 dark:text-red-400">{{ error }}</p>
          <p v-if="message" :class="messageIsError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300'" :role="messageIsError ? 'alert' : 'status'" aria-live="polite">{{ message }}</p>

          <div class="settings-form-actions">
            <router-link to="/settings/security" class="ui-button"><UiIcon name="back" />返回账号安全</router-link>
            <button id="settings-account-data-submit" type="submit" class="ui-button-primary" :disabled="submitting || (method !== 'password' && !codeSent)">
              {{ submitting ? '验证并导出中…' : '验证并下载' }}
            </button>
          </div>
        </form>
      </section>

      <SettingsAccountClosure class="account-data-closure" :verified-email="verifiedEmail" :verified-phone="verifiedPhone" :contacts-loading="contactsLoading" />
    </div>
  </section>
</template>

<style scoped>
.settings-focused-page { max-width: 1320px; margin-inline: 0 auto; }
.settings-focused-panel { display: grid; gap: 28px; padding: 24px 28px; }
.settings-route-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.settings-route-kicker { margin-bottom: 7px; color: var(--ui-accent); font-size: .75rem; font-weight: 700; }
.settings-route-section { display: grid; gap: 14px; }
.settings-route-section-separated { padding-top: 24px; border-top: 1px solid var(--ui-border); }
.settings-section-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.settings-section-heading h2 { color: var(--ui-ink); font-size: 1rem; font-weight: 700; }
.settings-section-heading p { margin-top: 4px; color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; }
.settings-scope-list { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; color: var(--ui-ink); font-size: .875rem; }
.settings-scope-list li { position: relative; padding-left: 18px; }
.settings-scope-list li::before { content: ''; position: absolute; top: .62em; left: 2px; width: 6px; height: 6px; border-radius: 999px; background: var(--ui-accent); }
.settings-callout { padding: 10px 12px; border: 1px solid var(--ui-border); border-radius: 8px; color: var(--ui-muted); background: color-mix(in srgb, var(--ui-subtle) 45%, var(--ui-surface)); font-size: .8125rem; line-height: 1.55; }
.settings-sensitive-badge { flex: none; border: 1px solid color-mix(in srgb, #a16207 34%, var(--ui-border)); border-radius: 999px; padding: 4px 8px; color: #854d0e; background: #fefce8; font-size: .7rem; font-weight: 650; }
.dark .settings-sensitive-badge { color: #fde68a; background: #422006; border-color: #854d0e; }
.settings-proof-option { display: flex; align-items: flex-start; gap: 10px; padding: 12px; border: 1px solid var(--ui-border); border-radius: 8px; cursor: pointer; }
.settings-proof-option:hover { background: color-mix(in srgb, var(--ui-subtle) 36%, transparent); }
.settings-proof-option > span { display: grid; gap: 3px; min-width: 0; }
.settings-proof-option > span > span:first-child { color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.settings-proof-option > span > span:last-child { color: var(--ui-muted); font-size: .75rem; line-height: 1.5; }
.settings-proof-disabled { opacity: .66; cursor: not-allowed; }
.settings-form-stack { display: grid; gap: 14px; }
.settings-field-label { display: block; margin-bottom: 6px; color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.settings-form-actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; padding-top: 2px; }
@media (min-width: 1280px) {
  .account-data-page .settings-focused-panel {
    grid-template-columns: minmax(0, 0.85fr) minmax(0, 1.15fr);
    align-items: start;
  }
  .account-data-page .settings-route-heading,
  .account-data-closure { grid-column: 1 / -1; }
  .account-data-proof { padding-top: 0; padding-inline-start: 24px; border-top: 0; border-inline-start: 1px solid var(--ui-border); }
}
@media (max-width: 560px) {
  .settings-focused-panel { padding: 20px 16px; }
  .settings-section-heading { display: block; }
  .settings-sensitive-badge { display: inline-flex; margin-top: 10px; }
  .settings-form-actions > .ui-button, .settings-form-actions > .ui-button-primary { flex: 1 1 auto; }
}
</style>
