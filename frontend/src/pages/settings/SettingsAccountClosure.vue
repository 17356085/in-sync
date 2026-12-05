<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import {
  requestAccountClosureCode,
  submitAccountClosure,
  type AccountClosureProof,
  type AccountCodeChannel,
} from '@/api/accountData'
import { useAuthStore, type AuthOperationContext } from '@/stores/auth'
import type { ApiError } from '@/types'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'

const CLOSURE_CONFIRMATION = '注销账号'

type ProofMethod = 'password' | AccountCodeChannel
type ClosureStage = 'code' | 'closure'

interface AuthBoundOperation {
  context: AuthOperationContext
  token: string
  sequence: number
}

const props = defineProps<{
  verifiedEmail: string | null
  verifiedPhone: string | null
  contactsLoading: boolean
}>()

const router = useRouter()
const authStore = useAuthStore()
const method = ref<ProofMethod>('password')
const destination = computed(() => method.value === 'email' ? props.verifiedEmail : props.verifiedPhone)
const codeLabel = computed(() => method.value === 'email' ? '邮箱验证码' : '短信验证码')
const confirmation = ref('')
const currentPassword = ref('')
const verificationCode = ref('')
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
  if (typeof data === 'object' && data !== null && !Array.isArray(data)) {
    const record = data as { message?: unknown; detail?: unknown }
    if (typeof record.message === 'string' && record.message.trim()) return record.message.trim()
    if (typeof record.detail === 'string' && record.detail.trim()) return record.detail.trim()
  }
  const fallback = (apiError as { message?: unknown } | null | undefined)?.message
  return typeof fallback === 'string' && fallback.trim() ? fallback.trim() : ''
}

function closureErrorMessage(apiError: unknown, stage: ClosureStage): string {
  const status = statusOf(apiError)
  if (status === 409 && stage === 'closure') return '请先移交社区管理权限，再注销账号。'
  if (status === 400) {
    return stage === 'code'
      ? '当前联系方式不可用于验证，请选择其他方式。'
      : '验证信息无效或验证码已过期，请重新验证。'
  }
  if (status === 401 || status === 403) return '登录状态已变化，请刷新页面后重试。'
  if (status === 429) return '请求过于频繁，请稍后再试。'
  if (status === 503 && stage === 'code') return '验证码服务暂不可用，请稍后再试。'
  return apiMessage(apiError) || (stage === 'code' ? '验证码发送失败，请稍后再试。' : '账号注销失败，请稍后重试。')
}

function clearSecrets(): void {
  currentPassword.value = ''
  verificationCode.value = ''
}

function resetForAuthChange(): void {
  operationSequence += 1
  clearCooldown()
  method.value = 'password'
  confirmation.value = ''
  clearSecrets()
  codeSent.value = false
  error.value = ''
  setFeedback('')
  submitting.value = false
}

function onMethodChanged(): void {
  error.value = ''
  setFeedback('')
  clearSecrets()
  codeSent.value = false
  clearCooldown()
}

function validateConfirmation(): boolean {
  if (confirmation.value !== CLOSURE_CONFIRMATION) {
    error.value = `请输入“${CLOSURE_CONFIRMATION}”以确认永久注销`
    return false
  }
  return true
}

async function requestCode(): Promise<void> {
  const channel = method.value
  const recipient = destination.value
  if (channel === 'password' || submitting.value || props.contactsLoading || cooldown.value > 0 || !recipient) return
  error.value = ''
  setFeedback('')
  if (!validateConfirmation()) return

  const operation = beginOperation()
  if (!operation) {
    error.value = '登录状态已变化，请刷新页面后重试'
    return
  }

  submitting.value = true
  try {
    await requestAccountClosureCode(operation.token, channel)
    if (!isCurrent(operation)) return
    codeSent.value = true
    verificationCode.value = ''
    setFeedback(`验证码已发送至 ${recipient}，请在有效期内完成注销。`)
    startCooldown()
  } catch (requestError: unknown) {
    if (!isCurrent(operation)) return
    error.value = closureErrorMessage(requestError, 'code')
  } finally {
    if (isCurrent(operation)) submitting.value = false
  }
}

async function submitClosure(): Promise<void> {
  if (submitting.value) return
  error.value = ''
  setFeedback('')
  if (!validateConfirmation()) return

  let proof: AccountClosureProof
  if (method.value === 'password') {
    if (!currentPassword.value) {
      error.value = '请输入当前密码'
      return
    }
    proof = { confirmation: CLOSURE_CONFIRMATION, currentPassword: currentPassword.value }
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
    proof = email
      ? { confirmation: CLOSURE_CONFIRMATION, emailCode: code }
      : { confirmation: CLOSURE_CONFIRMATION, phoneCode: code }
  }

  const operation = beginOperation()
  if (!operation) {
    error.value = '登录状态已变化，请刷新页面后重试'
    return
  }

  submitting.value = true
  try {
    const closureRequest = submitAccountClosure(operation.token, proof)
    clearSecrets()
    confirmation.value = ''
    const response = await closureRequest
    void response
    if (!isCurrent(operation)) return

    // Navigate first because logout remounts the current route on
    // auth-state-changed. The public receipt must be mounted before that event.
    try {
      await router.replace({ name: 'account-closed' })
      if (typeof window !== 'undefined') {
        window.history.replaceState(
          { ...(window.history.state || {}), accountClosureConfirmed: true },
          '',
          window.location.href,
        )
      }
    } finally {
      authStore.logout({ localOnly: true })
    }
  } catch (closureError: unknown) {
    if (!isCurrent(operation)) return
    setFeedback(closureErrorMessage(closureError, 'closure'), true)
  } finally {
    clearSecrets()
    if (isCurrent(operation)) submitting.value = false
  }
}

function invalidateOperations(): void {
  disposed = true
  operationSequence += 1
  clearCooldown()
}

function onBeforeUnload(): void {
  invalidateOperations()
}

onMounted(() => {
  window.addEventListener('beforeunload', onBeforeUnload)
})

watch(() => String(authStore.token || ''), (nextToken, previousToken) => {
  if (nextToken === previousToken || disposed) return
  resetForAuthChange()
})

watch(destination, (contact) => {
  if (contact || method.value === 'password') return
  method.value = 'password'
  codeSent.value = false
  clearCooldown()
  clearSecrets()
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
  <section aria-labelledby="settings-account-closure-title" class="account-closure-section">
    <div class="account-closure-heading">
      <div>
        <h2 id="settings-account-closure-title">永久注销账号</h2>
        <p>注销会立即退出登录，并移除你的私密账号资料和账号关联。</p>
      </div>
      <span class="account-closure-badge">不可撤销</span>
    </div>

    <div class="account-closure-warning" role="note">
      <p>本人帖子、评论和已发聊天记录会保留，并标记为已注销作者。聊天服务和通知服务会继续处理各自的收尾任务。</p>
      <p class="mt-2 font-medium">此操作不可撤销，请确认你已了解影响。</p>
    </div>

    <fieldset :disabled="submitting" class="account-closure-methods">
      <legend>验证方式</legend>
      <label class="account-closure-option">
        <input v-model="method" type="radio" name="account-closure-proof" value="password" class="mt-1" @change="onMethodChanged" />
        <span>
          <span class="block text-sm font-medium">当前密码</span>
          <span class="ui-muted block text-xs">使用当前密码确认注销。</span>
        </span>
      </label>
      <label class="account-closure-option" :class="!props.verifiedEmail ? 'account-closure-option-disabled' : ''">
        <input v-model="method" type="radio" name="account-closure-proof" value="email" :disabled="props.contactsLoading || !props.verifiedEmail" class="mt-1" @change="onMethodChanged" />
        <span>
          <span class="block text-sm font-medium">已验证邮箱</span>
          <span v-if="props.contactsLoading" class="ui-muted block text-xs">正在检查可用邮箱…</span>
          <span v-else-if="props.verifiedEmail" class="ui-muted block break-all text-xs">验证码将发送至 {{ props.verifiedEmail }}</span>
          <span v-else class="ui-muted block text-xs">当前没有可用的已验证邮箱，请先验证找回邮箱。</span>
        </span>
      </label>
      <label v-if="props.verifiedPhone" class="account-closure-option">
        <input v-model="method" type="radio" name="account-closure-proof" value="phone" :disabled="props.contactsLoading" class="mt-1" @change="onMethodChanged" />
        <span>
          <span class="block text-sm font-medium">已验证手机号</span>
          <span class="ui-muted block text-xs">{{ props.verifiedPhone }}</span>
        </span>
      </label>
    </fieldset>

    <form class="account-closure-form" @submit.prevent="submitClosure">
      <div class="account-closure-field">
        <label for="settings-account-closure-confirmation">输入“注销账号”确认</label>
        <input
          id="settings-account-closure-confirmation"
          v-model="confirmation"
          type="text"
          autocomplete="off"
          spellcheck="false"
          class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-red-300"
        />
      </div>

      <div v-if="method === 'password'" class="account-closure-field">
        <label for="settings-account-closure-current-password">当前密码</label>
        <input
          id="settings-account-closure-current-password"
          v-model="currentPassword"
          type="password"
          autocomplete="current-password"
          class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-red-300"
        />
      </div>

      <template v-else>
        <div class="flex flex-wrap items-center justify-between gap-3">
          <button id="settings-account-closure-request-code" type="button" class="ui-button" :disabled="submitting || props.contactsLoading || !destination || cooldown > 0" @click="requestCode">
            {{ cooldown > 0 ? `${cooldown} 秒后可重试` : (codeSent ? '重新发送验证码' : '发送验证码') }}
          </button>
        </div>
        <div v-if="codeSent" class="account-closure-field">
          <label :for="`settings-account-closure-${method}-code`">{{ codeLabel }}</label>
          <input
            :id="`settings-account-closure-${method}-code`"
            v-model.trim="verificationCode"
            type="text"
            inputmode="numeric"
            autocomplete="one-time-code"
            :maxlength="method === 'email' ? 8 : 10"
            :pattern="method === 'email' ? '[0-9]{8}' : '[0-9]{4,10}'"
            class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-red-300"
          />
        </div>
      </template>

      <p v-if="error" role="alert" aria-live="assertive" class="text-sm text-red-600 dark:text-red-400">{{ error }}</p>
      <p v-if="message" :class="messageIsError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300'" :role="messageIsError ? 'alert' : 'status'" aria-live="polite">{{ message }}</p>

      <button id="settings-account-closure-submit" type="submit" class="ui-button-primary account-closure-submit" :disabled="submitting">
        {{ submitting ? '确认注销中…' : '永久注销账号' }}
      </button>
    </form>
  </section>
</template>

<style scoped>
.account-closure-section { display: grid; gap: 16px; padding-top: 24px; border-top: 1px solid var(--ui-border); }
.account-closure-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.account-closure-heading h2 { color: #b91c1c; font-size: 1rem; font-weight: 700; }
.dark .account-closure-heading h2 { color: #fca5a5; }
.account-closure-heading p { margin-top: 4px; color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; }
.account-closure-badge { flex: none; border: 1px solid #fca5a5; border-radius: 999px; padding: 4px 8px; color: #b91c1c; background: #fff1f2; font-size: .7rem; font-weight: 700; }
.dark .account-closure-badge { border-color: #9f3451; color: #fecdd3; background: #3b2030; }
.account-closure-warning { padding: 12px 14px; border: 1px solid #fecaca; border-radius: 8px; color: #991b1b; background: #fff1f2; font-size: .8125rem; line-height: 1.6; }
.dark .account-closure-warning { border-color: #9f3451; color: #fecdd3; background: #3b2030; }
.account-closure-methods { display: grid; gap: 8px; }
.account-closure-methods legend { margin-bottom: 2px; color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.account-closure-option { display: flex; align-items: flex-start; gap: 10px; padding: 11px 12px; border: 1px solid var(--ui-border); border-radius: 8px; cursor: pointer; }
.account-closure-option:hover { background: color-mix(in srgb, var(--ui-subtle) 36%, transparent); }
.account-closure-option > span { display: grid; gap: 3px; min-width: 0; }
.account-closure-option > span > span:first-child { color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.account-closure-option > span > span:last-child { color: var(--ui-muted); font-size: .75rem; line-height: 1.5; }
.account-closure-option-disabled { opacity: .66; cursor: not-allowed; }
.account-closure-form { display: grid; gap: 14px; }
.account-closure-field { display: grid; gap: 6px; }
.account-closure-field > label { color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.account-closure-submit { width: max-content; background: #b91c1c; border-color: #b91c1c; }
.account-closure-submit:hover:not(:disabled) { background: #991b1b; }
@media (max-width: 560px) {
  .account-closure-heading { display: block; }
  .account-closure-badge { display: inline-flex; margin-top: 10px; }
  .account-closure-submit { width: 100%; }
}
</style>
