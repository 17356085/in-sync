<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { getRecoveryEmail, requestRecoveryEmailVerification, confirmRecoveryEmailVerification } from '@/api/settings'
import type { ApiError, RecoveryEmailStatus } from '@/types'

interface RecoveryForm {
  currentPassword: string
  code: string
}

const form = reactive<RecoveryForm>({ currentPassword: '', code: '' })
const recovery = ref<RecoveryEmailStatus | null>(null)
const loading = ref(true)
const submitting = ref(false)
const sent = ref(false)
const confirmed = ref(false)
const cooldown = ref(0)
const error = ref('')
const codeError = ref('')
const message = ref('')
const messageError = ref(false)
const passwordInput = ref<HTMLInputElement | null>(null)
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

function startCooldown(): void {
  clearCooldown()
  cooldown.value = RESEND_COOLDOWN_SECONDS
  cooldownTimer = setInterval(() => {
    if (cooldown.value <= 1) {
      clearCooldown()
      return
    }
    cooldown.value -= 1
  }, 1000)
}

function getStatus(apiError: unknown): number | undefined {
  const status = (apiError as ApiError | null | undefined)?.response?.status
  return typeof status === 'number' ? status : undefined
}

function getErrorMessage(apiError: unknown): string {
  const errorValue = apiError as ApiError | null | undefined
  const data = errorValue?.response?.data as { message?: unknown; detail?: unknown } | undefined
  return typeof data?.message === 'string'
    ? data.message
    : typeof data?.detail === 'string'
      ? data.detail
      : typeof errorValue?.message === 'string' ? errorValue.message : ''
}

function setMessage(nextMessage: string, isError = false): void {
  message.value = nextMessage
  messageError.value = isError
}

function isCurrent(sequence: number): boolean {
  return !disposed && sequence === operationSequence
}

async function loadRecoveryEmail(): Promise<void> {
  const sequence = ++operationSequence
  loading.value = true
  error.value = ''
  try {
    const status = await getRecoveryEmail()
    if (!isCurrent(sequence)) return
    recovery.value = status
    confirmed.value = status.verified
    if (status.verified) setMessage('已验证找回邮箱，无需重复操作')
    else if (!status.email) setMessage('请先在账户设置中保存邮箱，再进行验证', true)
    else {
      await nextTick()
      passwordInput.value?.focus()
    }
  } catch (loadError: unknown) {
    if (!isCurrent(sequence)) return
    error.value = getErrorMessage(loadError) || '找回邮箱状态加载失败，请重试'
  } finally {
    if (isCurrent(sequence)) loading.value = false
  }
}

async function requestCode(): Promise<void> {
  if (submitting.value || cooldown.value > 0 || !recovery.value?.email || recovery.value.verified) return
  error.value = ''
  codeError.value = ''
  setMessage('')
  if (!form.currentPassword) {
    setMessage('请输入当前密码', true)
    passwordInput.value?.focus()
    return
  }

  const sequence = ++operationSequence
  submitting.value = true
  try {
    await requestRecoveryEmailVerification(form.currentPassword)
    if (!isCurrent(sequence)) return
    sent.value = true
    form.code = ''
    setMessage(`已申请发送验证码至 ${recovery.value.email}。验证码 10 分钟内有效。`)
    // Re-enter the current password for every resend; do not keep it in the
    // form or browser autofill state after the server accepts the request.
    form.currentPassword = ''
    startCooldown()
    await nextTick()
    codeInput.value?.focus()
  } catch (requestError: unknown) {
    if (!isCurrent(sequence)) return
    const status = getStatus(requestError)
    const fallback = status === 429
      ? '请求过于频繁，请稍后再试'
      : status === 409
        ? '邮箱已验证，无需重复操作'
        : '验证码发送失败，请稍后再试'
    setMessage(getErrorMessage(requestError) || fallback, true)
  } finally {
    if (isCurrent(sequence)) submitting.value = false
  }
}

async function confirmCode(): Promise<void> {
  if (submitting.value || !sent.value || confirmed.value) return
  codeError.value = ''
  setMessage('')
  if (!/^\d{8}$/.test(form.code.trim())) {
    codeError.value = '请输入 8 位数字验证码'
    return
  }

  const sequence = ++operationSequence
  submitting.value = true
  try {
    await confirmRecoveryEmailVerification(form.code)
    if (!isCurrent(sequence)) return
    confirmed.value = true
    if (recovery.value) recovery.value = { ...recovery.value, verified: true }
    form.currentPassword = ''
    form.code = ''
    clearCooldown()
    setMessage('找回邮箱验证成功')
  } catch (confirmError: unknown) {
    if (!isCurrent(sequence)) return
    const status = getStatus(confirmError)
    const fallback = status === 400
      ? '验证码无效或已过期，请重新获取'
      : '邮箱验证失败，请稍后再试'
    setMessage(status === 400 ? fallback : (getErrorMessage(confirmError) || fallback), true)
  } finally {
    if (isCurrent(sequence)) submitting.value = false
  }
}

onMounted(() => {
  void loadRecoveryEmail()
})

onBeforeUnmount(() => {
  disposed = true
  operationSequence += 1
  clearCooldown()
})
</script>

<template>
  <section class="ui-page settings-focused-page recovery-email-page">
    <div class="ui-panel settings-focused-panel">
      <header class="settings-route-heading">
        <div>
          <p class="settings-route-kicker">账号安全</p>
        <h1 class="ui-title">验证找回邮箱</h1>
        <p class="ui-description">验证当前保存的邮箱后，它才能用于找回密码。</p>
        </div>
      </header>

      <div v-if="loading" class="ui-muted mt-6 text-sm" role="status" aria-live="polite">正在加载找回邮箱状态…</div>

      <div v-else class="mt-6 space-y-5" :aria-busy="submitting">
        <div v-if="error" class="ui-error flex flex-wrap items-center justify-between gap-3 text-sm" role="alert">
          <span>{{ error }}</span>
          <button type="button" class="ui-button px-3 py-1.5 text-xs" @click="loadRecoveryEmail">重试</button>
        </div>

        <template v-else-if="recovery?.verified || confirmed">
          <div class="settings-success-state" role="status" aria-live="polite">
            {{ message || '找回邮箱已验证' }}
          </div>
          <p v-if="recovery?.email" class="settings-contact-summary">当前找回邮箱：<strong>{{ recovery.email }}</strong></p>
        </template>

        <template v-else-if="!recovery?.email">
          <div class="ui-error text-sm" role="alert">
            请先在账户设置中保存邮箱，再进行验证。
          </div>
          <router-link to="/settings?tab=account" class="ui-button"><UiIcon name="back" />返回账户信息</router-link>
        </template>

        <form v-else class="space-y-4" @submit.prevent="sent ? confirmCode() : requestCode()">
          <p class="settings-contact-summary">当前找回邮箱：<strong>{{ recovery.email }}</strong></p>

          <div class="settings-field">
            <label for="settings-recovery-email-current-password">当前密码</label>
            <input
              id="settings-recovery-email-current-password"
              ref="passwordInput"
              v-model="form.currentPassword"
              type="password"
              autocomplete="current-password"
              placeholder="请输入当前密码"
              class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
            />
          </div>

          <div v-if="sent" class="settings-field">
            <div class="flex items-end gap-2">
              <div class="min-w-0 flex-1">
                <label for="settings-recovery-email-code">邮箱验证码</label>
                <input
                  id="settings-recovery-email-code"
                  ref="codeInput"
                  v-model.trim="form.code"
                  type="text"
                  inputmode="numeric"
                  autocomplete="one-time-code"
                  maxlength="8"
                  pattern="[0-9]{8}"
                  placeholder="请输入 8 位验证码"
                  :aria-invalid="codeError ? 'true' : 'false'"
                  :aria-describedby="codeError ? 'settings-recovery-email-code-error' : undefined"
                  class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]"
                />
              </div>
              <button
                id="settings-recovery-email-resend"
                type="button"
                class="ui-button h-auto shrink-0 px-3 py-2 text-xs disabled:cursor-not-allowed"
                :disabled="submitting || cooldown > 0"
                @click="requestCode"
              >
                {{ cooldown > 0 ? `${cooldown}s 后重试` : '重新发送' }}
              </button>
            </div>
            <p v-if="codeError" id="settings-recovery-email-code-error" role="alert" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ codeError }}</p>
          </div>

          <p v-if="message" :class="messageError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300'" :role="messageError ? 'alert' : 'status'" aria-live="polite">{{ message }}</p>

          <div class="settings-form-actions">
            <router-link to="/settings?tab=account" class="ui-button"><UiIcon name="back" />返回账户信息</router-link>
            <button id="settings-recovery-email-submit" type="submit" class="ui-button-primary disabled:opacity-60" :disabled="submitting || cooldown > 0 && !sent">
              {{ submitting ? (sent ? '验证中…' : '发送中…') : (sent ? '确认邮箱' : '发送验证码') }}
            </button>
          </div>
        </form>
      </div>
    </div>
  </section>
</template>

<style scoped>
.settings-focused-page { max-width: 760px; margin-inline: 0 auto; }
.settings-focused-panel { display: grid; gap: 24px; padding: 24px 28px; }
.settings-route-heading { display: flex; align-items: flex-start; gap: 16px; }
.settings-route-kicker { margin-bottom: 7px; color: var(--ui-accent); font-size: .75rem; font-weight: 700; }
.settings-field { display: grid; gap: 6px; }
.settings-field > label { color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.settings-contact-summary { color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; }
.settings-contact-summary strong { color: var(--ui-ink); font-weight: 650; }
.settings-success-state { padding: 12px 14px; border: 1px solid #86efac; border-radius: 8px; color: #166534; background: #f0fdf4; font-size: .875rem; line-height: 1.55; }
.dark .settings-success-state { border-color: #166534; color: #bbf7d0; background: #052e16; }
.settings-form-actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; padding-top: 2px; }
@media (max-width: 560px) {
  .settings-focused-panel { padding: 20px 16px; }
  .settings-form-actions > .ui-button, .settings-form-actions > .ui-button-primary { flex: 1 1 auto; }
}
</style>
