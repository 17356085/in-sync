<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { confirmPasswordReset, requestPasswordReset } from '@/api/auth'
import { isValidEmail, getPasswordError, isStrongPassword } from '@/utils/validators'
import type { ApiError } from '@/types'

interface ResetForm {
  email: string
  code: string
  newPassword: string
  confirmPassword: string
}

interface ResetErrors {
  email: string
  code: string
  newPassword: string
  confirmPassword: string
}

const router = useRouter()
const form = reactive<ResetForm>({ email: '', code: '', newPassword: '', confirmPassword: '' })
const errors = reactive<ResetErrors>({ email: '', code: '', newPassword: '', confirmPassword: '' })
const requestedEmail = ref('')
const requestSent = ref(false)
const completed = ref(false)
const loading = ref(false)
const cooldown = ref(0)
const message = ref('')
const messageError = ref(false)
const emailInput = ref<HTMLInputElement | null>(null)
const codeInput = ref<HTMLInputElement | null>(null)

let cooldownTimer: ReturnType<typeof setInterval> | null = null
let operationSequence = 0
let disposed = false

const RESEND_COOLDOWN_SECONDS = 60

function clearCooldown(): void {
  if (cooldownTimer !== null) {
    clearInterval(cooldownTimer)
    cooldownTimer = null
  }
  cooldown.value = 0
}

function startCooldown(seconds = RESEND_COOLDOWN_SECONDS): void {
  clearCooldown()
  cooldown.value = seconds
  cooldownTimer = setInterval(() => {
    if (cooldown.value <= 1) {
      clearCooldown()
      return
    }
    cooldown.value -= 1
  }, 1000)
}

function clearErrors(): void {
  errors.email = ''
  errors.code = ''
  errors.newPassword = ''
  errors.confirmPassword = ''
}

function setMessage(nextMessage: string, isError = false): void {
  message.value = nextMessage
  messageError.value = isError
}

function getStatus(error: unknown): number | undefined {
  const status = (error as ApiError | null | undefined)?.response?.status
  return typeof status === 'number' ? status : undefined
}

function getErrorMessage(error: unknown): string {
  const apiError = error as ApiError | null | undefined
  const data = apiError?.response?.data as { message?: unknown; detail?: unknown } | undefined
  return typeof data?.message === 'string'
    ? data.message
    : typeof data?.detail === 'string'
      ? data.detail
      : typeof apiError?.message === 'string' ? apiError.message : ''
}

function validateEmail(): boolean {
  const email = form.email.trim().toLowerCase()
  if (!email) {
    errors.email = '请输入邮箱'
    return false
  }
  if (!isValidEmail(email)) {
    errors.email = '邮箱格式不正确'
    return false
  }
  errors.email = ''
  return true
}

function validateConfirmation(): boolean {
  let valid = true
  const code = form.code.trim()
  if (!/^\d{8}$/.test(code)) {
    errors.code = '请输入 8 位数字验证码'
    valid = false
  }
  if (!isStrongPassword(form.newPassword)) {
    errors.newPassword = getPasswordError(form.newPassword) || '至少 8 位且包含大小写字母与数字'
    valid = false
  }
  if (form.confirmPassword !== form.newPassword) {
    errors.confirmPassword = '两次输入的新密码不一致'
    valid = false
  }
  return valid
}

function isCurrentOperation(sequence: number, email: string): boolean {
  return !disposed && sequence === operationSequence && email === form.email.trim().toLowerCase()
}

function resetAddressState(): void {
  operationSequence += 1
  loading.value = false
  requestSent.value = false
  requestedEmail.value = ''
  form.code = ''
  form.newPassword = ''
  form.confirmPassword = ''
  clearErrors()
  clearCooldown()
  setMessage('')
}

async function sendCode(): Promise<void> {
  if (loading.value || cooldown.value > 0 || completed.value) return
  clearErrors()
  setMessage('')
  if (!validateEmail()) return

  const email = form.email.trim().toLowerCase()
  const sequence = ++operationSequence
  loading.value = true
  try {
    await requestPasswordReset({ email })
    if (!isCurrentOperation(sequence, email)) return
    requestedEmail.value = email
    form.email = email
    requestSent.value = true
    setMessage('')
    startCooldown()
    await nextTick()
    codeInput.value?.focus()
  } catch (error: unknown) {
    if (!isCurrentOperation(sequence, email)) return
    const status = getStatus(error)
    const fallback = status === 429
      ? '请求过于频繁，请稍后再试'
      : status === 503
        ? '邮箱验证服务暂不可用，请稍后再试'
        : '验证码发送失败，请稍后再试'
    setMessage(getErrorMessage(error) || fallback, true)
  } finally {
    if (isCurrentOperation(sequence, email)) loading.value = false
  }
}

async function confirmReset(): Promise<void> {
  if (loading.value || !requestSent.value || completed.value) return
  clearErrors()
  setMessage('')
  if (!validateEmail() || form.email.trim().toLowerCase() !== requestedEmail.value || !validateConfirmation()) {
    if (form.email.trim().toLowerCase() !== requestedEmail.value && !errors.email) {
      errors.email = '邮箱已变更，请重新获取验证码'
    }
    return
  }

  const email = requestedEmail.value
  const sequence = ++operationSequence
  loading.value = true
  try {
    await confirmPasswordReset({
      email,
      code: form.code,
      newPassword: form.newPassword,
    })
    if (!isCurrentOperation(sequence, email)) return
    completed.value = true
    // Do not retain credentials in the page after a successful reset.
    form.code = ''
    form.newPassword = ''
    form.confirmPassword = ''
    clearCooldown()
    setMessage('密码已重置，请使用新密码重新登录。')
  } catch (error: unknown) {
    if (!isCurrentOperation(sequence, email)) return
    const status = getStatus(error)
    const fallback = status === 400
      ? '验证码无效或已过期，请重新获取'
      : '密码重置失败，请稍后再试'
    setMessage(status === 400 ? fallback : (getErrorMessage(error) || fallback), true)
  } finally {
    if (isCurrentOperation(sequence, email)) loading.value = false
  }
}

async function returnToLogin(): Promise<void> {
  try {
    await router?.push({ name: 'discover' })
  } catch (_) {
    // The login event remains useful even if an already-current route rejects
    // a redundant navigation.
  }
  try {
    window.dispatchEvent(new CustomEvent('open-login-modal', { detail: { source: 'password-reset' } }))
  } catch (_) {}
}

watch(() => form.email, (value, previous) => {
  if (value.trim().toLowerCase() === previous.trim().toLowerCase()) return
  if (requestSent.value || requestedEmail.value) resetAddressState()
}, { flush: 'sync' })

onMounted(() => {
  void nextTick(() => emailInput.value?.focus())
})

onBeforeUnmount(() => {
  disposed = true
  operationSequence += 1
  clearCooldown()
})
</script>

<template>
  <section class="ui-page mx-auto max-w-xl px-4 py-10">
    <div class="ui-panel p-5 sm:p-6">
      <div class="space-y-2">
        <h1 class="ui-title">重置密码</h1>
        <p class="ui-description">通过已绑定邮箱验证身份，设置一个新的登录密码。</p>
      </div>

      <form v-if="!completed" class="mt-6 space-y-4" :aria-busy="loading" @submit.prevent="requestSent ? confirmReset() : sendCode()">
        <div>
          <label for="password-reset-email" class="mb-1 block text-sm font-medium">邮箱</label>
          <input
            id="password-reset-email"
            ref="emailInput"
            v-model="form.email"
            type="email"
            :disabled="loading"
            autocomplete="email"
            inputmode="email"
            placeholder="name@example.com"
            :aria-invalid="errors.email ? 'true' : 'false'"
            :aria-describedby="errors.email ? 'password-reset-email-error' : undefined"
            class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
          />
          <p v-if="errors.email" id="password-reset-email-error" role="alert" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.email }}</p>
        </div>

        <div v-if="requestSent" class="space-y-4 border-t border-gray-200 pt-4 dark:border-gray-700">
          <p class="ui-muted text-sm" role="status" aria-live="polite">
            {{ message || '如果邮箱符合找回条件，我们会向该邮箱发送验证码' }}
          </p>

          <div>
            <div class="flex items-end gap-2">
              <div class="min-w-0 flex-1">
                <label for="password-reset-code" class="mb-1 block text-sm font-medium">邮箱验证码</label>
                <input
                  id="password-reset-code"
                  ref="codeInput"
                  v-model.trim="form.code"
                  type="text"
                  inputmode="numeric"
                  autocomplete="one-time-code"
                  maxlength="8"
                  pattern="[0-9]{8}"
                  placeholder="请输入 8 位验证码"
                  :aria-invalid="errors.code ? 'true' : 'false'"
                  :aria-describedby="errors.code ? 'password-reset-code-error' : undefined"
                  class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
                />
              </div>
              <button
                id="password-reset-resend"
                type="button"
                class="ui-button h-auto shrink-0 px-3 py-2 text-xs disabled:cursor-not-allowed"
                :disabled="loading || cooldown > 0"
                @click="sendCode"
              >
                {{ cooldown > 0 ? `${cooldown}s 后重试` : '重新发送' }}
              </button>
            </div>
            <p v-if="errors.code" id="password-reset-code-error" role="alert" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.code }}</p>
          </div>

          <div>
            <label for="password-reset-new-password" class="mb-1 block text-sm font-medium">新密码</label>
            <input
              id="password-reset-new-password"
              v-model="form.newPassword"
              type="password"
              autocomplete="new-password"
              placeholder="至少 8 位且含大小写字母和数字"
              :aria-invalid="errors.newPassword ? 'true' : 'false'"
              :aria-describedby="errors.newPassword ? 'password-reset-new-password-error' : undefined"
              class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            />
            <p v-if="errors.newPassword" id="password-reset-new-password-error" role="alert" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.newPassword }}</p>
          </div>

          <div>
            <label for="password-reset-confirm-password" class="mb-1 block text-sm font-medium">确认新密码</label>
            <input
              id="password-reset-confirm-password"
              v-model="form.confirmPassword"
              type="password"
              autocomplete="new-password"
              placeholder="再次输入新密码"
              :aria-invalid="errors.confirmPassword ? 'true' : 'false'"
              :aria-describedby="errors.confirmPassword ? 'password-reset-confirm-password-error' : undefined"
              class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            />
            <p v-if="errors.confirmPassword" id="password-reset-confirm-password-error" role="alert" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.confirmPassword }}</p>
          </div>
        </div>

        <p v-if="message" :class="messageError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300'" :role="messageError ? 'alert' : 'status'" aria-live="polite">{{ message }}</p>

        <div class="flex flex-wrap items-center justify-between gap-2 pt-1">
          <router-link to="/discover" class="ui-button">取消</router-link>
          <button id="password-reset-submit" type="submit" class="ui-button-primary disabled:opacity-60" :disabled="loading || cooldown > 0 && !requestSent">
            {{ loading ? (requestSent ? '重置中…' : '发送中…') : (requestSent ? '重置密码' : '发送验证码') }}
          </button>
        </div>
      </form>

      <div v-else class="mt-6 space-y-4" role="status" aria-live="polite">
        <div class="border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-700 dark:border-emerald-900/50 dark:bg-emerald-950/30 dark:text-emerald-300">
          {{ message }}
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <button type="button" class="ui-button-primary" @click="returnToLogin">返回登录</button>
          <router-link to="/discover" class="ui-button">返回发现</router-link>
        </div>
      </div>
    </div>
  </section>
</template>
