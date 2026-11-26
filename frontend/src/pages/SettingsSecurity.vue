<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  confirmSecurityContact,
  getSecurityContacts,
  getSecuritySessions,
  requestSecurityContact,
  requestSecurityContactIdentityCode,
  revokeCurrentSecuritySession,
  revokeSecuritySession,
  type SecurityContactProof,
} from '@/api/security'
import { useAuthStore } from '@/stores/auth'
import type { ApiError, SecurityContactChannel, SecurityContacts, SecuritySession } from '@/types'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'
import UiIcon from '@/components/UiIcon.vue'
import { isValidEmail, isValidPhone } from '@/utils/validators'

interface ContactForm {
  value: string
  currentPassword: string
  code: string
}

interface AuthOwner {
  token: string
  generation: number
}

const router = useRouter()
const authStore = useAuthStore()
const contacts = ref<SecurityContacts | null>(null)
const sessions = ref<SecuritySession[]>([])
const currentTracked = ref(true)
const contactsLoading = ref(true)
const sessionsLoading = ref(true)
const contactsError = ref('')
const sessionsError = ref('')
const contactMessage = ref('')
const sessionMessage = ref('')
const sessionMessageError = ref(false)
const activeChannel = ref<SecurityContactChannel | null>(null)
const codeSent = ref(false)
const contactSubmitting = ref(false)
const contactError = ref('')
const codeError = ref('')
const identityMethod = ref<'password' | SecurityContactChannel>('password')
const identityCode = ref('')
const identityCodeSent = ref(false)
const cooldown = ref(0)
const revokingId = ref<string | null>(null)
const form = reactive<ContactForm>({ value: '', currentPassword: '', code: '' })

let cooldownTimer: ReturnType<typeof setInterval> | null = null
let operationSequence = 0
let contactsLoadSequence = 0
let sessionsLoadSequence = 0
let disposed = false

const orderedSessions = computed(() => [...sessions.value].sort((left, right) => {
  const leftTime = Date.parse(left.createdAt)
  const rightTime = Date.parse(right.createdAt)
  if (!Number.isFinite(leftTime) || !Number.isFinite(rightTime)) return 0
  return rightTime - leftTime
}))

const contactLabel = computed(() => activeChannel.value === 'phone' ? '手机号' : '邮箱')
const contactCodeHint = computed(() => activeChannel.value === 'phone' ? '请输入 4-10 位数字验证码' : '请输入 8 位数字验证码')
const verifiedEmail = computed(() => contacts.value?.emailVerified ? contacts.value.email : null)
const verifiedPhone = computed(() => contacts.value?.phoneVerified ? contacts.value.phone : null)
const identityDestination = computed(() => {
  if (identityMethod.value === 'email') return verifiedEmail.value
  if (identityMethod.value === 'phone' && verifiedPhone.value) return `尾号 ${verifiedPhone.value.slice(-4)} 的手机号`
  return null
})

function errorMessage(error: unknown, fallback: string): string {
  const apiError = error as ApiError | null | undefined
  const data = apiError?.response?.data as { message?: unknown; detail?: unknown } | undefined
  if (typeof data?.message === 'string' && data.message.trim()) return data.message
  if (typeof data?.detail === 'string' && data.detail.trim()) return data.detail
  if (typeof apiError?.message === 'string' && apiError.message.trim()) return apiError.message
  return fallback
}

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

function isCurrent(sequence: number): boolean {
  return !disposed && sequence === operationSequence
}

function captureAuthOwner(): AuthOwner | null {
  const token = String(authStore.token || '').trim()
  if (!hasRealToken(token) || token !== getStoredAccessToken()) return null
  return { token, generation: authStore.getAuthGeneration() }
}

function ownsAuthSession(owner: AuthOwner): boolean {
  return !disposed
    && authStore.getAuthGeneration() === owner.generation
    && String(authStore.token || '').trim() === owner.token
    && getStoredAccessToken() === owner.token
}

async function loadContacts(): Promise<void> {
  const sequence = ++contactsLoadSequence
  const owner = captureAuthOwner()
  if (!owner) {
    contactsLoading.value = false
    contactsError.value = '请登录后再加载联系方式'
    return
  }
  contactsLoading.value = true
  contactsError.value = ''
  try {
    const next = await getSecurityContacts()
    if (disposed || sequence !== contactsLoadSequence || !ownsAuthSession(owner)) return
    contacts.value = next
  } catch (error: unknown) {
    if (!disposed && sequence === contactsLoadSequence && ownsAuthSession(owner)) contactsError.value = errorMessage(error, '联系方式加载失败，请重试')
  } finally {
    if (!disposed && sequence === contactsLoadSequence) contactsLoading.value = false
  }
}

async function loadSessions(): Promise<void> {
  const sequence = ++sessionsLoadSequence
  const owner = captureAuthOwner()
  if (!owner) {
    sessionsLoading.value = false
    sessionsError.value = '请登录后再加载登录会话'
    return
  }
  sessionsLoading.value = true
  sessionsError.value = ''
  try {
    const next = await getSecuritySessions()
    if (disposed || sequence !== sessionsLoadSequence || !ownsAuthSession(owner)) return
    sessions.value = next.sessions
    currentTracked.value = next.currentTracked
  } catch (error: unknown) {
    if (!disposed && sequence === sessionsLoadSequence && ownsAuthSession(owner)) sessionsError.value = errorMessage(error, '登录会话加载失败，请重试')
  } finally {
    if (!disposed && sequence === sessionsLoadSequence) sessionsLoading.value = false
  }
}

function normalizeContactValue(channel: SecurityContactChannel): string {
  const value = form.value.trim()
  return channel === 'email' ? value.toLowerCase() : value
}

function openContactEditor(channel: SecurityContactChannel, value = ''): void {
  if (contactSubmitting.value) return
  operationSequence += 1
  activeChannel.value = channel
  form.value = value
  identityMethod.value = 'password'
  clearIdentity()
  form.code = ''
  codeSent.value = false
  contactError.value = ''
  codeError.value = ''
  contactMessage.value = ''
}

function closeContactEditor(): void {
  if (contactSubmitting.value) return
  operationSequence += 1
  activeChannel.value = null
  form.value = ''
  clearIdentity()
  form.code = ''
  codeSent.value = false
  contactError.value = ''
  codeError.value = ''
}

function clearIdentity(): void {
  form.currentPassword = ''
  identityCode.value = ''
  identityCodeSent.value = false
}

function onIdentityMethodChanged(): void {
  clearIdentity()
  contactError.value = ''
  contactMessage.value = ''
}

function validateContactValue(channel: SecurityContactChannel, value: string): boolean {
  if (channel === 'email') {
    if (value.length > 255) {
      contactError.value = '邮箱长度不能超过 255 个字符'
      return false
    }
    if (!isValidEmail(value)) {
      contactError.value = '请输入有效邮箱地址'
      return false
    }
  } else if (!isValidPhone(value)) {
    contactError.value = '请输入有效手机号（1 开头的 11 位）'
    return false
  }
  return true
}

async function requestIdentityCode(): Promise<void> {
  const target = activeChannel.value
  const channel = identityMethod.value
  const destination = identityDestination.value
  if (!target || channel === 'password' || !destination || codeSent.value || contactSubmitting.value) return
  contactError.value = ''
  contactMessage.value = ''
  const owner = captureAuthOwner()
  if (!owner) {
    contactError.value = '登录状态已变化，请刷新页面后重试'
    return
  }
  const sequence = ++operationSequence
  contactSubmitting.value = true
  try {
    await requestSecurityContactIdentityCode(target, channel)
    if (!isCurrent(sequence) || !ownsAuthSession(owner)) return
    identityCode.value = ''
    identityCodeSent.value = true
    contactMessage.value = `身份验证码已发送至 ${destination}`
  } catch (error: unknown) {
    if (isCurrent(sequence) && ownsAuthSession(owner)) contactError.value = errorMessage(error, '身份验证码发送失败，请稍后再试')
  } finally {
    if (isCurrent(sequence)) contactSubmitting.value = false
  }
}

function contactProof(): SecurityContactProof | null {
  if (identityMethod.value === 'password') {
    if (form.currentPassword) return { currentPassword: form.currentPassword }
    contactError.value = '请输入当前密码'
    return null
  }
  if (!identityDestination.value || !identityCodeSent.value) {
    contactError.value = '请先获取身份验证码'
    return null
  }
  const email = identityMethod.value === 'email'
  if (!(email ? /^\d{8}$/ : /^\d{4,10}$/).test(identityCode.value)) {
    contactError.value = '请输入身份验证码'
    return null
  }
  return email ? { emailCode: identityCode.value } : { phoneCode: identityCode.value }
}

async function requestCode(): Promise<void> {
  const channel = activeChannel.value
  if (!channel || contactSubmitting.value || cooldown.value > 0) return
  contactError.value = ''
  codeError.value = ''
  contactMessage.value = ''
  const value = normalizeContactValue(channel)
  if (!validateContactValue(channel, value)) return
  const proof = contactProof()
  if (!proof) return

  const owner = captureAuthOwner()
  if (!owner) {
    contactError.value = '登录状态已变化，请刷新页面后重试'
    return
  }
  const sequence = ++operationSequence
  contactSubmitting.value = true
  try {
    const requested = requestSecurityContact(channel, value, proof)
    form.currentPassword = ''
    identityCode.value = ''
    await requested
    if (!isCurrent(sequence) || !ownsAuthSession(owner)) return
    form.value = value
    clearIdentity()
    form.code = ''
    codeSent.value = true
    startCooldown()
    contactMessage.value = `验证码已发送至 ${value}，请在有效期内完成确认。`
  } catch (error: unknown) {
    if (isCurrent(sequence) && ownsAuthSession(owner)) contactError.value = errorMessage(error, '验证码发送失败，请稍后再试')
  } finally {
    if (isCurrent(sequence)) contactSubmitting.value = false
  }
}

function validateCode(channel: SecurityContactChannel, code: string): boolean {
  const pattern = channel === 'email' ? /^\d{8}$/ : /^\d{4,10}$/
  if (!pattern.test(code.trim())) {
    codeError.value = channel === 'email' ? '请输入 8 位数字验证码' : '请输入 4-10 位数字验证码'
    return false
  }
  return true
}

async function confirmCode(): Promise<void> {
  const channel = activeChannel.value
  if (!channel || !codeSent.value || contactSubmitting.value) return
  contactError.value = ''
  codeError.value = ''
  const value = normalizeContactValue(channel)
  if (!validateCode(channel, form.code)) return

  const owner = captureAuthOwner()
  if (!owner) {
    codeError.value = '登录状态已变化，请刷新页面后重试'
    return
  }
  const sequence = ++operationSequence
  contactSubmitting.value = true
  try {
    await confirmSecurityContact(channel, value, form.code)
    if (!isCurrent(sequence) || !ownsAuthSession(owner)) return
    authStore.logout({ localOnly: true })
    await router.replace({ name: 'discover', query: { login: '1' } })
  } catch (error: unknown) {
    if (isCurrent(sequence) && ownsAuthSession(owner)) codeError.value = errorMessage(error, '联系方式确认失败，请稍后再试')
  } finally {
    if (isCurrent(sequence)) contactSubmitting.value = false
  }
}

function statusLabel(status: SecuritySession['status']): string {
  if (status === 'active') return '当前有效'
  if (status === 'revoked') return '已撤销'
  return '已过期'
}

function formatTimestamp(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' }).format(date)
}

async function revokeSession(session: SecuritySession): Promise<void> {
  if (session.status !== 'active' || revokingId.value !== null) return
  const owner = captureAuthOwner()
  if (!owner) {
    sessionMessageError.value = true
    sessionMessage.value = '登录状态已变化，请刷新页面后重试'
    return
  }
  revokingId.value = session.id
  sessionMessage.value = ''
  sessionMessageError.value = false
  try {
    if (session.current) {
      await revokeCurrentSecuritySession()
      if (!ownsAuthSession(owner)) return
      authStore.logout({ localOnly: true })
      await router.replace({ name: 'discover', query: { login: '1' } })
      return
    }
    await revokeSecuritySession(session.id)
    if (!ownsAuthSession(owner)) return
    const found = sessions.value.find((candidate) => candidate.id === session.id)
    if (found) found.status = 'revoked'
    sessionMessage.value = '已撤销该登录会话'
  } catch (error: unknown) {
    if (!ownsAuthSession(owner)) return
    sessionMessageError.value = true
    sessionMessage.value = errorMessage(error, '登录会话撤销失败，请稍后再试')
  } finally {
    if (revokingId.value === session.id) revokingId.value = null
  }
}

watch(() => authStore.token, () => {
  contacts.value = null
  sessions.value = []
  contactSubmitting.value = false
  revokingId.value = null
  contactMessage.value = ''
  sessionMessage.value = ''
  closeContactEditor()
  clearCooldown()
  void loadContacts()
  void loadSessions()
}, { immediate: true })

onBeforeUnmount(() => {
  disposed = true
  operationSequence += 1
  clearCooldown()
})
</script>

<template>
  <section class="ui-page settings-focused-page security-page">
    <div class="ui-panel settings-focused-panel">
      <header class="settings-route-heading">
        <div>
          <p class="settings-route-kicker">账户设置</p>
        <h1 class="ui-title">账号安全</h1>
        <p class="ui-description">管理登录会话和安全联系方式。联系方式确认后，现有登录会话会全部失效。</p>
        </div>
      </header>

      <section aria-labelledby="settings-security-contacts-title" class="settings-route-section">
        <div class="settings-section-heading">
          <div>
            <h2 id="settings-security-contacts-title">安全联系方式</h2>
            <p>先验证当前身份，再确认新的邮箱或手机号。</p>
          </div>
          <span class="settings-sensitive-badge">敏感操作</span>
        </div>

        <div v-if="contactsLoading" class="ui-muted text-sm" role="status" aria-live="polite">正在加载联系方式…</div>
        <div v-else-if="contactsError" class="ui-error flex flex-wrap items-center justify-between gap-3 text-sm" role="alert">
          <span>{{ contactsError }}</span>
          <button type="button" class="ui-button px-3 py-1.5 text-xs" @click="loadContacts">重试</button>
        </div>
        <div v-else-if="contacts" class="space-y-3">
          <div class="settings-contact-grid">
            <article class="settings-contact-card">
              <div class="settings-contact-card-head">
                <div class="min-w-0">
                  <h3>电子邮箱</h3>
                  <p>{{ contacts.email || '未设置' }}</p>
                </div>
                <span :class="contacts.emailVerified ? 'contact-verified' : 'ui-muted'" class="contact-status">
                  {{ contacts.emailVerified ? '已验证' : '未验证' }}
                </span>
              </div>
              <button id="settings-security-email-change" type="button" class="ui-button contact-edit-button" :disabled="contactSubmitting" @click="openContactEditor('email')">
                {{ contacts.email ? '更换邮箱' : '添加邮箱' }}
              </button>
            </article>

            <article class="settings-contact-card">
              <div class="settings-contact-card-head">
                <div class="min-w-0">
                  <h3>手机号</h3>
                  <p>{{ contacts.phone || '未设置' }}</p>
                </div>
                <span :class="contacts.phoneVerified ? 'contact-verified' : 'ui-muted'" class="contact-status">
                  {{ contacts.phoneVerified ? '已验证' : '未验证' }}
                </span>
              </div>
              <button id="settings-security-phone-change" type="button" class="ui-button contact-edit-button" :disabled="contactSubmitting" @click="openContactEditor('phone')">
                {{ contacts.phone ? '更换手机号' : '添加手机号' }}
              </button>
            </article>
          </div>
          <div class="security-secondary-links">
            <router-link to="/settings/recovery-email" class="ui-link">验证找回邮箱</router-link>
            <router-link id="settings-security-account-data" to="/settings/data" class="ui-link">导出账户数据</router-link>
          </div>

          <form v-if="activeChannel" class="security-contact-editor" @submit.prevent="codeSent ? confirmCode() : requestCode()">
            <div class="security-editor-heading">
              <div>
                <h3>{{ codeSent ? `确认新的${contactLabel}` : `设置新的${contactLabel}` }}</h3>
                <p>{{ codeSent ? contactCodeHint : `验证码会发送到新的${contactLabel}。` }}</p>
              </div>
              <button type="button" class="ui-icon-button" aria-label="关闭编辑" title="关闭编辑" :disabled="contactSubmitting" @click="closeContactEditor">
                <UiIcon name="close" />
              </button>
            </div>

            <div class="security-editor-body">
              <div class="settings-field">
                <label for="settings-security-contact-value">新的{{ contactLabel }}</label>
                <input id="settings-security-contact-value" v-model.trim="form.value" :type="activeChannel === 'email' ? 'email' : 'tel'" :inputmode="activeChannel === 'email' ? undefined : 'tel'" :readonly="codeSent" autocomplete="off" required class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]" />
              </div>
              <div v-if="!codeSent" class="space-y-3">
                <div v-if="verifiedEmail || verifiedPhone" class="settings-field">
                  <label for="settings-security-identity-method">身份验证方式</label>
                  <select id="settings-security-identity-method" v-model="identityMethod" :disabled="contactSubmitting"
                    class="ui-field text-sm" @change="onIdentityMethodChanged">
                    <option value="password">当前密码</option>
                    <option v-if="verifiedEmail" value="email">已验证邮箱</option>
                    <option v-if="verifiedPhone" value="phone">已验证手机号</option>
                  </select>
                </div>
                <div v-if="identityMethod === 'password'" class="settings-field">
                  <label for="settings-security-current-password">当前密码</label>
                  <input id="settings-security-current-password" v-model="form.currentPassword" type="password" autocomplete="current-password" required class="ui-field text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]" />
                </div>
                <template v-else>
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="ui-muted break-all text-sm">{{ identityDestination }}</span>
                    <button id="settings-security-identity-request" type="button" class="ui-button" :disabled="contactSubmitting || !identityDestination" @click="requestIdentityCode">
                      {{ identityCodeSent ? '重新获取身份验证码' : '获取身份验证码' }}
                    </button>
                  </div>
                  <div v-if="identityCodeSent" class="settings-field">
                    <label for="settings-security-identity-code">身份验证码</label>
                    <input id="settings-security-identity-code" v-model.trim="identityCode" type="text" inputmode="numeric"
                      autocomplete="one-time-code" :maxlength="identityMethod === 'email' ? 8 : 10" required class="ui-field text-sm" />
                  </div>
                </template>
              </div>
              <div v-else class="settings-field">
                <label for="settings-security-contact-code">验证码</label>
                <div class="flex items-end gap-2">
                  <input id="settings-security-contact-code" v-model.trim="form.code" type="text" inputmode="numeric" autocomplete="one-time-code" :maxlength="activeChannel === 'email' ? 8 : 10" required class="ui-field min-w-0 flex-1 text-sm focus:outline-none focus:ring-2 focus:ring-[var(--ui-accent-soft)]" />
                  <button id="settings-security-contact-resend" type="button" class="ui-button shrink-0 px-3 py-2 text-xs disabled:cursor-not-allowed" :disabled="contactSubmitting || cooldown > 0" @click="openContactEditor(activeChannel, form.value)">
                    {{ cooldown > 0 ? `${cooldown} 秒后可重试` : '重新发送' }}
                  </button>
                </div>
              </div>
              <p v-if="contactError" role="alert" aria-live="assertive" class="text-sm text-red-600 dark:text-red-400">{{ contactError }}</p>
              <p v-if="codeError" role="alert" aria-live="assertive" class="text-sm text-red-600 dark:text-red-400">{{ codeError }}</p>
              <p v-if="contactMessage" role="status" aria-live="polite" class="text-sm text-emerald-700 dark:text-emerald-300">{{ contactMessage }}</p>
              <div class="settings-form-actions">
                <button type="button" class="ui-button" :disabled="contactSubmitting" @click="closeContactEditor">取消</button>
                <button id="settings-security-contact-submit" type="submit" class="ui-button-primary" :disabled="contactSubmitting || (!codeSent && (cooldown > 0 || (identityMethod !== 'password' && !identityCodeSent)))">
                  {{ contactSubmitting ? (codeSent ? '确认中…' : '发送中…') : (codeSent ? '确认更换' : cooldown > 0 ? `${cooldown} 秒后可重试` : '发送新联系方式验证码') }}
                </button>
              </div>
            </div>
          </form>
        </div>
      </section>

      <section aria-labelledby="settings-security-sessions-title" class="settings-route-section settings-route-section-separated">
        <div class="settings-section-heading">
          <div>
            <h2 id="settings-security-sessions-title">登录会话</h2>
            <p>按最近登录时间显示此账号的会话历史。</p>
          </div>
        </div>

        <div v-if="sessionsLoading" class="ui-muted text-sm" role="status" aria-live="polite">正在加载登录会话…</div>
        <div v-else-if="sessionsError" class="ui-error flex flex-wrap items-center justify-between gap-3 text-sm" role="alert">
          <span>{{ sessionsError }}</span>
          <button type="button" class="ui-button px-3 py-1.5 text-xs" @click="loadSessions">重试</button>
        </div>
        <template v-else>
          <div v-if="!currentTracked" class="border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800 dark:border-amber-900/50 dark:bg-amber-950/30 dark:text-amber-200" role="note">
            当前登录会话尚未被安全中心追踪，因此无法从这里撤销。重新登录后，新会话会显示在这里。
          </div>
          <p v-if="sessionMessage" :class="sessionMessageError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300'" :role="sessionMessageError ? 'alert' : 'status'" aria-live="polite">{{ sessionMessage }}</p>
          <div v-if="orderedSessions.length" class="security-session-list">
            <article v-for="session in orderedSessions" :key="session.id" class="security-session-row">
              <div class="security-session-copy">
                <div class="security-session-title">
                  <h3>{{ session.device }}</h3>
                  <span class="ui-tag">{{ statusLabel(session.status) }}</span>
                  <span v-if="session.current" class="session-current">本设备</span>
                </div>
                <p class="ui-muted"><span class="sr-only">创建时间：</span><time :datetime="session.createdAt">{{ formatTimestamp(session.createdAt) }}</time></p>
                <p class="ui-muted"><span class="sr-only">失效时间：</span>失效于 <time :datetime="session.expiresAt">{{ formatTimestamp(session.expiresAt) }}</time></p>
              </div>
              <button v-if="session.status === 'active'" :id="`settings-security-session-revoke-${session.id}`" type="button" class="ui-button security-session-action" :disabled="revokingId !== null" @click="revokeSession(session)">
                {{ revokingId === session.id ? '撤销中…' : (session.current ? '退出此设备' : '撤销会话') }}
              </button>
            </article>
          </div>
          <p v-else class="ui-muted text-sm">暂无登录会话历史。</p>
        </template>
      </section>

      <div class="settings-footer-action">
        <router-link to="/settings?tab=account" class="ui-button">返回账户信息</router-link>
      </div>
    </div>
  </section>
</template>

<style scoped>
.settings-focused-page { max-width: 1260px; margin-inline: 0 auto; }
.settings-focused-panel { display: grid; gap: 28px; padding: 24px 28px; }
.settings-route-heading { display: flex; align-items: flex-start; gap: 16px; }
.settings-route-kicker { margin-bottom: 7px; color: var(--ui-accent); font-size: .75rem; font-weight: 700; }
.settings-route-section { display: grid; gap: 16px; }
.settings-route-section-separated { padding-top: 24px; border-top: 1px solid var(--ui-border); }
.settings-section-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.settings-section-heading h2 { color: var(--ui-ink); font-size: 1rem; font-weight: 700; }
.settings-section-heading p { margin-top: 4px; color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; }
.settings-sensitive-badge { flex: none; border: 1px solid color-mix(in srgb, #a16207 34%, var(--ui-border)); border-radius: 999px; padding: 4px 8px; color: #854d0e; background: #fefce8; font-size: .7rem; font-weight: 650; }
.dark .settings-sensitive-badge { color: #fde68a; background: #422006; border-color: #854d0e; }
.settings-contact-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.settings-contact-card { display: grid; gap: 16px; min-width: 0; padding: 14px; border: 1px solid var(--ui-border); border-radius: 8px; background: color-mix(in srgb, var(--ui-subtle) 32%, var(--ui-surface)); }
.settings-contact-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; }
.settings-contact-card h3 { color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.settings-contact-card p { margin-top: 5px; overflow-wrap: anywhere; color: var(--ui-ink); font-size: .8125rem; }
.contact-status { flex: none; font-size: .7rem; }
.contact-verified { color: #047857; font-weight: 650; }
.dark .contact-verified { color: #6ee7b7; }
.contact-edit-button { width: max-content; min-height: 36px; padding-inline: 10px; font-size: .75rem; }
.security-secondary-links { display: flex; flex-wrap: wrap; gap: 16px; font-size: .8125rem; }
.security-secondary-links .ui-link { color: var(--ui-accent); text-decoration: underline; text-underline-offset: 3px; }
.security-contact-editor { display: grid; gap: 16px; padding: 16px; border: 1px solid color-mix(in srgb, var(--ui-accent) 45%, var(--ui-border)); border-radius: 8px; background: color-mix(in srgb, var(--ui-subtle) 52%, var(--ui-surface)); }
.security-editor-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; }
.security-editor-heading h3 { color: var(--ui-ink); font-size: .875rem; font-weight: 700; }
.security-editor-heading p { margin-top: 4px; color: var(--ui-muted); font-size: .75rem; }
.security-editor-heading > button { flex: none; padding: 2px 6px; border-radius: 6px; color: var(--ui-muted); font-size: 1.15rem; line-height: 1; }
.security-editor-heading > button:hover { background: var(--ui-subtle); color: var(--ui-ink); }
.security-editor-body { display: grid; gap: 12px; }
.settings-field { display: grid; gap: 6px; }
.settings-field > label { color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.settings-form-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; padding-top: 2px; }
.security-session-list { border-top: 1px solid var(--ui-border); }
.security-session-row { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; padding: 14px 0; border-bottom: 1px solid var(--ui-border); }
.security-session-copy { min-width: 0; display: grid; gap: 4px; font-size: .75rem; line-height: 1.5; }
.security-session-title { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.security-session-title h3 { color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.session-current { color: var(--ui-accent); font-size: .7rem; font-weight: 650; }
.security-session-action { flex: none; min-height: 36px; padding-inline: 10px; font-size: .75rem; }
.settings-footer-action { padding-top: 2px; }
@media (max-width: 680px) {
  .settings-focused-panel { padding: 20px 16px; }
  .settings-section-heading { display: block; }
  .settings-sensitive-badge { display: inline-flex; margin-top: 10px; }
  .settings-contact-grid { grid-template-columns: 1fr; }
}
@media (max-width: 500px) {
  .security-session-row { flex-direction: column; }
  .security-session-action { width: 100%; }
  .settings-form-actions > .ui-button, .settings-form-actions > .ui-button-primary { flex: 1 1 auto; }
}
</style>
