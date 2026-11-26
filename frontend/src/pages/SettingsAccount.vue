<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { storeToRefs } from 'pinia'
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { getMyBasicInfo, updateMyBasicInfo, updateMyPassword } from '@/api/settings'
import { useAuthStore } from '@/stores/auth'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'
import { isValidUsername, isStrongPassword, getPasswordError } from '@/utils/validators'
import type { ApiError, BasicInfoPayload, BasicInfoResponse, Id } from '@/types'

interface PasswordForm {
  current: string
  next: string
  confirm: string
}

interface AccountErrors {
  username: string
  currentPassword: string
  newPassword: string
  confirmPassword: string
}

interface AccountForm {
  username: string
  phone: string
  email: string
}

interface SessionContext {
  token: string
  epoch: number
  ownerId: Id | null
}

const EMPTY_ACCOUNT: AccountForm = { username: '', phone: '', email: '' }
const DECIMAL_ID_PATTERN = /^[1-9]\d*$/
// JSON numbers must stay within JavaScript's safe range. Decimal strings do
// not lose precision and may represent the backend's signed Java long range.
const MAX_DECIMAL_ID_STRING = '9223372036854775807'
const BASIC_INFO_RESPONSE_ERROR = '账户信息响应无效，请重试'
const PROFILE_RESPONSE_UNCONFIRMED = '保存结果无法确认，请重新加载账户信息核实'
const ACCOUNT_OWNER_MISMATCH = '账号状态已变更，账户归属不一致，请刷新页面后重试'

class BasicInfoResponseError extends Error {
  constructor() {
    super(BASIC_INFO_RESPONSE_ERROR)
    this.name = 'BasicInfoResponseError'
    Object.setPrototypeOf(this, new.target.prototype)
  }
}

class BasicInfoResponseOwnerMismatchError extends Error {
  constructor() {
    super(ACCOUNT_OWNER_MISMATCH)
    this.name = 'BasicInfoResponseOwnerMismatchError'
    Object.setPrototypeOf(this, new.target.prototype)
  }
}

const authStore = useAuthStore()
const { token, user } = storeToRefs(authStore)
const profile = reactive<AccountForm>({ ...EMPTY_ACCOUNT })
const profileBaseline = ref(accountSnapshot(profile))
const errors = reactive<AccountErrors>({ username: '', currentPassword: '', newPassword: '', confirmPassword: '' })
const savingProfile = ref(false)
const savingPassword = ref(false)
const accountLoading = ref(false)
const accountLoaded = ref(false)
const accountLoadError = ref('')
const profileMessage = ref('')
const profileMessageError = ref(false)
const passwordMessage = ref('')
const passwordMessageError = ref(false)
const pwd = reactive<PasswordForm>({ current: '', next: '', confirm: '' })

let disposed = false
let sessionEpoch = 0
let profileLoadSeq = 0
let profileSaveSeq = 0
let passwordSeq = 0
let reloadTimer: ReturnType<typeof setTimeout> | null = null
let profileMessageTimer: ReturnType<typeof setTimeout> | null = null
let passwordMessageTimer: ReturnType<typeof setTimeout> | null = null
let profileMessageVersion = 0
let passwordMessageVersion = 0
let observedToken = ''
let observedStoredToken = ''
let observedOwnerKey: string | null = null
let confirmedOwnerKey: string | null = null

const emit = defineEmits<{
  'dirty-change': [dirty: boolean]
}>()

function accountSnapshot(value: Partial<AccountForm>): string {
  return JSON.stringify({
    username: String(value.username || ''),
    phone: String(value.phone || ''),
    email: String(value.email || ''),
  })
}

function normalizeAccount(value: Partial<BasicInfoPayload> | null | undefined): AccountForm {
  return {
    username: String(value?.username ?? ''),
    phone: String(value?.phone ?? ''),
    email: String(value?.email ?? ''),
  }
}

function normalizeResponseId(value: unknown): Id | null {
  if (typeof value === 'number') return Number.isSafeInteger(value) && value > 0 ? value : null
  if (typeof value !== 'string'
    || !DECIMAL_ID_PATTERN.test(value)
    || value.length > MAX_DECIMAL_ID_STRING.length
    || (value.length === MAX_DECIMAL_ID_STRING.length && value > MAX_DECIMAL_ID_STRING)) return null
  return value
}

interface BasicInfoResponseIdentity {
  record: Record<string, unknown>
  id: Id
}

function parseBasicInfoResponseIdentity(value: unknown): BasicInfoResponseIdentity {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) throw new BasicInfoResponseError()
  const record = value as Record<string, unknown>
  const hasOwn = (field: string): boolean => Object.prototype.hasOwnProperty.call(record, field)
  const id = hasOwn('id') ? normalizeResponseId(record.id) : null
  if (id === null) throw new BasicInfoResponseError()

  return { record, id }
}

function validateBasicInfoResponse(value: unknown): BasicInfoResponse {
  const { record, id } = parseBasicInfoResponseIdentity(value)
  const hasOwn = (field: string): boolean => Object.prototype.hasOwnProperty.call(record, field)
  if (!hasOwn('username') || typeof record.username !== 'string' || !record.username.trim()
    || !hasOwn('phone') || (record.phone !== null && (typeof record.phone !== 'string' || !record.phone.trim()))
    || !hasOwn('email') || (record.email !== null && (typeof record.email !== 'string' || !record.email.trim()))) {
    throw new BasicInfoResponseError()
  }

  return {
    id,
    username: record.username,
    phone: record.phone,
    email: record.email,
  }
}

function assertResponseOwner(value: unknown): void {
  const { id } = parseBasicInfoResponseIdentity(value)
  const expectedOwnerKey = idKey(currentOwnerId()) ?? confirmedOwnerKey
  if (expectedOwnerKey !== null && expectedOwnerKey !== idKey(id)) {
    throw new BasicInfoResponseOwnerMismatchError()
  }
}

function normalizeId(value: unknown): Id | null {
  if (typeof value === 'number') return Number.isSafeInteger(value) && value > 0 ? value : null
  if (typeof value === 'string' && value.trim()) return value.trim()
  return null
}

function idKey(value: unknown): string | null {
  const normalized = normalizeId(value)
  return normalized === null ? null : String(normalized)
}

function currentToken(): string {
  return String(token.value || '').trim()
}

function storedToken(): string {
  return String(getStoredAccessToken() || '').trim()
}

function currentOwnerId(): Id | null {
  return normalizeId(user.value?.id ?? user.value?.userId)
}

function captureSession(): SessionContext | null {
  const accessToken = currentToken()
  if (!hasRealToken(accessToken) || accessToken !== storedToken()) return null
  return { token: accessToken, epoch: sessionEpoch, ownerId: currentOwnerId() }
}

function clearUnavailableSession(): void {
  resetAccountStateForSession()
  accountLoadError.value = hasRealToken(currentToken())
    ? '账号状态已变更，请刷新页面后重试'
    : '请登录后再加载账户信息'
}

function sameOwner(expected: Id | null, actual: Id | null): boolean {
  // Header hydration fills an identity after a token-only session starts.
  if (expected === null) return true
  return actual !== null && idKey(expected) === idKey(actual)
}

function isCurrentSession(context: SessionContext): boolean {
  return !disposed
    && context.epoch === sessionEpoch
    && currentToken() === context.token
    && storedToken() === context.token
    && sameOwner(context.ownerId, currentOwnerId())
}

function isCurrentOperation(context: SessionContext, sequence: number, currentSequence: number): boolean {
  return isCurrentSession(context) && sequence === currentSequence
}

function passwordHasValue(): boolean {
  return Boolean(pwd.current || pwd.next || pwd.confirm)
}

const accountDirty = computed(() => accountSnapshot(profile) !== profileBaseline.value || passwordHasValue())
watch(accountDirty, (dirty) => {
  emit('dirty-change', dirty)
}, { immediate: true })

function getApiErrorMessage(error: unknown, fallback = ''): string {
  const e = error as ApiError | null | undefined
  return e?.response?.data?.message || e?.message || fallback
}

function clearErrors(): void {
  errors.username = ''
  errors.currentPassword = ''
  errors.newPassword = ''
  errors.confirmPassword = ''
}

function clearProfileMessageTimer(): void {
  if (profileMessageTimer !== null) {
    clearTimeout(profileMessageTimer)
    profileMessageTimer = null
  }
  profileMessageVersion += 1
}

function clearPasswordMessageTimer(): void {
  if (passwordMessageTimer !== null) {
    clearTimeout(passwordMessageTimer)
    passwordMessageTimer = null
  }
  passwordMessageVersion += 1
}

function setProfileMessage(message: string, isError = false): void {
  profileMessage.value = message
  profileMessageError.value = isError
  clearProfileMessageTimer()
  const version = ++profileMessageVersion
  const messageEpoch = sessionEpoch
  profileMessageTimer = setTimeout(() => {
    profileMessageTimer = null
    if (disposed || messageEpoch !== sessionEpoch || version !== profileMessageVersion) return
    profileMessage.value = ''
    profileMessageError.value = false
  }, isError ? 4000 : 3000)
}

function setPasswordMessage(message: string, isError = false, persistent = false): void {
  passwordMessage.value = message
  passwordMessageError.value = isError
  clearPasswordMessageTimer()
  if (persistent) return
  const version = ++passwordMessageVersion
  const messageEpoch = sessionEpoch
  passwordMessageTimer = setTimeout(() => {
    passwordMessageTimer = null
    if (disposed || messageEpoch !== sessionEpoch || version !== passwordMessageVersion) return
    passwordMessage.value = ''
    passwordMessageError.value = false
  }, isError ? 4000 : 3000)
}

function invalidateOperations(): void {
  profileLoadSeq += 1
  profileSaveSeq += 1
  passwordSeq += 1
  sessionEpoch += 1
}

function resetAccountStateForSession(): void {
  invalidateOperations()
  profile.username = ''
  profile.phone = ''
  profile.email = ''
  profileBaseline.value = accountSnapshot(profile)
  accountLoading.value = false
  accountLoaded.value = false
  accountLoadError.value = ''
  confirmedOwnerKey = null
  savingProfile.value = false
  savingPassword.value = false
  pwd.current = ''
  pwd.next = ''
  pwd.confirm = ''
  clearErrors()
  clearProfileMessageTimer()
  clearPasswordMessageTimer()
  profileMessage.value = ''
  profileMessageError.value = false
  passwordMessage.value = ''
  passwordMessageError.value = false
}

function scheduleProfileReload(): void {
  if (disposed || reloadTimer !== null) return
  reloadTimer = setTimeout(() => {
    reloadTimer = null
    if (!disposed) void reloadProfile()
  }, 0)
}

function observeSessionChange(): boolean {
  const nextToken = currentToken()
  const nextStoredToken = storedToken()
  const nextOwnerKey = idKey(currentOwnerId())
  const tokenChanged = nextToken !== observedToken || nextStoredToken !== observedStoredToken
  const sameTokenHydration = !tokenChanged && observedOwnerKey === null && nextOwnerKey !== null
  const hydratedOwnerMismatch = sameTokenHydration
    && confirmedOwnerKey !== null
    && nextOwnerKey !== confirmedOwnerKey
  const ownerChanged = (!sameTokenHydration && nextOwnerKey !== observedOwnerKey) || hydratedOwnerMismatch
  observedToken = nextToken
  observedStoredToken = nextStoredToken
  observedOwnerKey = nextOwnerKey
  return tokenChanged || ownerChanged
}

function handleSessionSignal(): void {
  if (disposed || !observeSessionChange()) return
  resetAccountStateForSession()
  scheduleProfileReload()
}

function forceAuthSessionSignal(): void {
  if (disposed) return
  if (reloadTimer !== null) {
    clearTimeout(reloadTimer)
    reloadTimer = null
  }
  resetAccountStateForSession()
  scheduleProfileReload()
}

function clearStateOnSessionDrift(context: SessionContext, sequence: number, currentSequence: number): void {
  if (disposed || sequence !== currentSequence) return
  if (currentToken() === context.token
    && storedToken() === context.token
    && sameOwner(context.ownerId, currentOwnerId())) return
  observedToken = currentToken()
  observedStoredToken = storedToken()
  observedOwnerKey = idKey(currentOwnerId())
  clearUnavailableSession()
}

function clearStateOnOwnerMismatch(): void {
  resetAccountStateForSession()
  accountLoadError.value = ACCOUNT_OWNER_MISMATCH
}

async function reloadProfile(): Promise<void> {
  if (disposed) return
  if (savingProfile.value) {
    setProfileMessage('保存进行中，请稍候', true)
    return
  }
  const sequence = ++profileLoadSeq
  const context = captureSession()
  if (!context) {
    if (!disposed && sequence === profileLoadSeq) clearUnavailableSession()
    return
  }

  accountLoading.value = true
  accountLoadError.value = ''
  try {
    const data = await getMyBasicInfo()
    if (!isCurrentOperation(context, sequence, profileLoadSeq)) return
    assertResponseOwner(data)
    const response = validateBasicInfoResponse(data)
    confirmedOwnerKey = idKey(response.id)
    profile.username = response.username
    profile.phone = response.phone ?? ''
    profile.email = response.email ?? ''
    profileBaseline.value = accountSnapshot(normalizeAccount(response))
    accountLoaded.value = true
    clearErrors()
  } catch (error: unknown) {
    if (!isCurrentOperation(context, sequence, profileLoadSeq)) return
    if (error instanceof BasicInfoResponseOwnerMismatchError) {
      clearStateOnOwnerMismatch()
      return
    }
    accountLoaded.value = false
    accountLoadError.value = getApiErrorMessage(error, '账户信息加载失败，请重试')
  } finally {
    clearStateOnSessionDrift(context, sequence, profileLoadSeq)
    if (isCurrentOperation(context, sequence, profileLoadSeq)) accountLoading.value = false
  }
}

function validateProfile(): boolean {
  clearErrors()
  if (!isValidUsername(profile.username)) {
    errors.username = '3-64 位字母、数字或下划线'
    return false
  }
  return true
}

async function onSaveProfile(): Promise<void> {
  if (!accountLoaded.value) {
    setProfileMessage(accountLoadError.value || '账户信息加载失败，请重试后再保存', true)
    return
  }
  if (savingProfile.value || accountLoading.value) return
  if (!validateProfile()) return
  const context = captureSession()
  if (!context) {
    clearUnavailableSession()
    return
  }
  const sequence = ++profileSaveSeq
  const submitted = normalizeAccount(profile)
  savingProfile.value = true
  clearProfileMessageTimer()
  profileMessage.value = ''
  profileMessageError.value = false
  try {
    // Contacts are managed by the security center after they are verified. Do
    // not send them back through the general account PATCH, even when the
    // server response includes their current values.
    const data = await updateMyBasicInfo({ username: submitted.username })
    if (!isCurrentOperation(context, sequence, profileSaveSeq)) return
    assertResponseOwner(data)
    const server = validateBasicInfoResponse(data)
    confirmedOwnerKey = idKey(server.id)
    const current = normalizeAccount(profile)
    profile.username = current.username !== submitted.username ? current.username : server.username
    profile.phone = current.phone !== submitted.phone ? current.phone : (server.phone ?? '')
    profile.email = current.email !== submitted.email ? current.email : (server.email ?? '')
    profileBaseline.value = accountSnapshot(normalizeAccount(server))
    const confirmedOwnerId = currentOwnerId()
    const ownerId = confirmedOwnerId !== null
      && (context.ownerId === null || sameOwner(context.ownerId, confirmedOwnerId))
      ? confirmedOwnerId
      : null
    if (ownerId !== null && isCurrentSession(context)) {
      authStore.updateCurrentUser({ username: server.username, phone: server.phone, email: server.email })
      try {
        window.dispatchEvent(new CustomEvent('profile-updated', { detail: { id: ownerId, username: server.username } }))
      } catch (_) {}
    }
    setProfileMessage('保存成功')
  } catch (error: unknown) {
    if (!isCurrentOperation(context, sequence, profileSaveSeq)) return
    if (error instanceof BasicInfoResponseOwnerMismatchError) {
      clearStateOnOwnerMismatch()
      return
    }
    if (error instanceof BasicInfoResponseError) {
      setProfileMessage(PROFILE_RESPONSE_UNCONFIRMED, true)
      return
    }
    const msg = getApiErrorMessage(error)
    if (/用户名/.test(msg)) errors.username = msg
    setProfileMessage(msg || '保存失败', true)
  } finally {
    clearStateOnSessionDrift(context, sequence, profileSaveSeq)
    if (isCurrentOperation(context, sequence, profileSaveSeq)) savingProfile.value = false
  }
}

function resetPwdForm(): void {
  pwd.current = ''
  pwd.next = ''
  pwd.confirm = ''
  clearErrors()
}

function validatePasswordForm(): boolean {
  clearErrors()
  if (!pwd.current) { errors.currentPassword = '请输入当前密码'; return false }
  if (!isStrongPassword(pwd.next)) { errors.newPassword = getPasswordError(pwd.next) || '至少 8 位且包含大小写字母与数字'; return false }
  if (pwd.confirm !== pwd.next) { errors.confirmPassword = '两次输入的新密码不一致'; return false }
  return true
}

async function onChangePassword(): Promise<void> {
  if (!accountLoaded.value) {
    setPasswordMessage(accountLoadError.value || '账户信息加载失败，请重试后再保存', true)
    return
  }
  if (savingPassword.value) return
  if (!validatePasswordForm()) return
  const context = captureSession()
  if (!context) {
    clearUnavailableSession()
    return
  }
  const sequence = ++passwordSeq
  const submitted = { current: pwd.current, next: pwd.next, confirm: pwd.confirm }
  savingPassword.value = true
  clearPasswordMessageTimer()
  passwordMessage.value = ''
  passwordMessageError.value = false
  try {
    await updateMyPassword({ currentPassword: submitted.current, newPassword: submitted.next })
    if (!isCurrentOperation(context, sequence, passwordSeq)) return
    if (pwd.current === submitted.current) pwd.current = ''
    if (pwd.next === submitted.next) pwd.next = ''
    if (pwd.confirm === submitted.confirm) pwd.confirm = ''
    setPasswordMessage('密码已修改')
  } catch (error: unknown) {
    if (!isCurrentOperation(context, sequence, passwordSeq)) return
    const msg = getApiErrorMessage(error)
    if (/当前密码/.test(msg) || /不正确/.test(msg)) { errors.currentPassword = '当前密码不正确' }
    const unconfirmed = error instanceof Error && error.name === 'PasswordUpdateUnconfirmedError'
    setPasswordMessage(msg || '修改失败', true, unconfirmed)
  } finally {
    clearStateOnSessionDrift(context, sequence, passwordSeq)
    if (isCurrentOperation(context, sequence, passwordSeq)) savingPassword.value = false
  }
}

watch(
  [() => currentToken(), () => storedToken(), () => idKey(currentOwnerId())],
  () => handleSessionSignal(),
  { flush: 'sync' },
)

function onAuthStateChanged(): void {
  if (disposed) return
  observeSessionChange()
  forceAuthSessionSignal()
}

onMounted(() => {
  observedToken = currentToken()
  observedStoredToken = storedToken()
  observedOwnerKey = idKey(currentOwnerId())
  window.addEventListener('auth-state-changed', onAuthStateChanged)
  void reloadProfile()
})

onBeforeUnmount(() => {
  disposed = true
  if (reloadTimer !== null) {
    clearTimeout(reloadTimer)
    reloadTimer = null
  }
  clearProfileMessageTimer()
  clearPasswordMessageTimer()
  invalidateOperations()
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
})
</script>

<template>
  <div class="settings-tab-content">
    <div v-if="accountLoadError" role="alert" aria-live="assertive" class="ui-error settings-inline-error">
      <span>{{ accountLoadError }}</span>
      <button type="button" class="ui-button self-start px-3 py-1.5 text-xs sm:self-auto" :disabled="accountLoading" @click="reloadProfile">
        {{ accountLoading ? '重试中...' : '重试' }}
      </button>
    </div>
    <div v-if="accountLoading && !accountLoaded" class="ui-muted text-sm" role="status" aria-live="polite">正在加载账户信息...</div>

    <section class="settings-section" aria-labelledby="settings-account-profile-title">
      <div class="settings-section-heading">
        <div>
          <h2 id="settings-account-profile-title">账户信息</h2>
          <p>账户名用于登录后识别你，修改后会同步到社区显示。</p>
        </div>
      </div>
      <fieldset :disabled="!accountLoaded || accountLoading" class="settings-form-stack">
        <legend class="sr-only">账户信息</legend>
        <div class="settings-field">
          <label for="settings-account-username">账户名</label>
          <input id="settings-account-username" v-model.trim="profile.username" type="text" maxlength="64" placeholder="3-64 位字母、数字或下划线"
                 :aria-invalid="errors.username ? 'true' : 'false'" :aria-describedby="errors.username ? 'settings-account-username-error' : undefined"
                 class="ui-field text-sm" />
          <p v-if="errors.username" id="settings-account-username-error" role="alert" aria-live="assertive" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.username }}</p>
        </div>
        <div class="settings-form-actions">
          <span v-if="profileMessage" role="status" aria-live="polite" :class="['text-xs sm:mr-auto', profileMessageError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300']">{{ profileMessage }}</span>
          <button type="button" class="ui-button" @click="reloadProfile">重置</button>
          <button type="button" class="ui-button-primary"
                  :disabled="savingProfile || !accountLoaded || accountLoading" @click="onSaveProfile">{{ savingProfile ? '保存中…' : '保存修改' }}</button>
        </div>
      </fieldset>
    </section>

    <section id="settings-account-contacts" class="settings-section">
      <div class="settings-section-heading">
        <div>
          <h2>联系方式</h2>
          <p>邮箱和手机号只能在账号安全中心更换或验证。</p>
        </div>
      </div>
      <dl class="settings-contact-grid">
        <div class="settings-contact-value">
          <dt>电子邮箱</dt>
          <dd>{{ profile.email || '未设置' }}</dd>
        </div>
        <div class="settings-contact-value">
          <dt>手机号</dt>
          <dd>{{ profile.phone || '未设置' }}</dd>
        </div>
      </dl>
      <router-link id="settings-account-security" to="/settings/security" class="ui-button inline-flex">
        <UiIcon name="settings" />
        管理账号安全
      </router-link>
    </section>

    <section class="settings-section" aria-labelledby="settings-account-password-title">
      <div class="settings-section-heading">
        <div>
          <h2 id="settings-account-password-title">修改密码</h2>
          <p>使用强密码保护账号。密码仅用于本次验证，不会被保存到页面。</p>
        </div>
        <span class="settings-sensitive-badge">敏感操作</span>
      </div>
      <fieldset :disabled="!accountLoaded || accountLoading" class="settings-form-stack">
        <legend class="sr-only">修改密码</legend>
        <div class="settings-field">
          <label for="settings-account-current-password">当前密码</label>
          <input id="settings-account-current-password" v-model="pwd.current" type="password" autocomplete="current-password" placeholder="请输入当前密码"
                 :aria-invalid="errors.currentPassword ? 'true' : 'false'" :aria-describedby="errors.currentPassword ? 'settings-account-current-password-error' : undefined"
                 class="ui-field text-sm" />
          <p v-if="errors.currentPassword" id="settings-account-current-password-error" role="alert" aria-live="assertive" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.currentPassword }}</p>
        </div>
        <div class="settings-field">
          <label for="settings-account-new-password">新密码</label>
          <input id="settings-account-new-password" v-model="pwd.next" type="password" autocomplete="new-password" placeholder="至少 8 位且含大小写字母和数字"
                 :aria-invalid="errors.newPassword ? 'true' : 'false'" :aria-describedby="errors.newPassword ? 'settings-account-new-password-error' : undefined"
                 class="ui-field text-sm" />
          <p v-if="errors.newPassword" id="settings-account-new-password-error" role="alert" aria-live="assertive" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.newPassword }}</p>
        </div>
        <div class="settings-field">
          <label for="settings-account-confirm-password">确认新密码</label>
          <input id="settings-account-confirm-password" v-model="pwd.confirm" type="password" autocomplete="new-password" placeholder="再次输入新密码"
                 :aria-invalid="errors.confirmPassword ? 'true' : 'false'" :aria-describedby="errors.confirmPassword ? 'settings-account-confirm-password-error' : undefined"
                 class="ui-field text-sm" />
          <p v-if="errors.confirmPassword" id="settings-account-confirm-password-error" role="alert" aria-live="assertive" class="mt-1 text-xs text-red-600 dark:text-red-400">{{ errors.confirmPassword }}</p>
        </div>

        <div class="settings-form-actions">
          <span v-if="passwordMessage" role="status" aria-live="polite" :class="['text-xs sm:mr-auto', passwordMessageError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300']">{{ passwordMessage }}</span>
          <button type="button" class="ui-button" @click="resetPwdForm">清空</button>
          <button type="button" class="ui-button-primary"
                  :disabled="savingPassword || !accountLoaded || accountLoading" @click="onChangePassword">{{ savingPassword ? '修改中…' : '修改密码' }}</button>
        </div>
      </fieldset>
    </section>

    <section class="settings-section settings-section-last" aria-labelledby="settings-account-recovery-title">
      <div class="settings-section-heading">
        <div>
          <h2 id="settings-account-recovery-title">找回邮箱</h2>
          <p>验证当前保存的邮箱后，它才能用于找回密码。</p>
        </div>
      </div>
      <div>
        <router-link id="settings-account-recovery-email" to="/settings/recovery-email" class="ui-button">
          验证找回邮箱
        </router-link>
      </div>
    </section>
  </div>
</template>

<style scoped>
.settings-tab-content { display: grid; gap: 24px; }
.settings-inline-error { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px; }
.settings-section { display: grid; gap: 16px; padding-bottom: 24px; border-bottom: 1px solid var(--ui-border); }
.settings-section-last { padding-bottom: 0; border-bottom: 0; }
.settings-section-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.settings-section-heading h2 { color: var(--ui-ink); font-size: 1rem; font-weight: 700; line-height: 1.4; }
.settings-section-heading p { max-width: 64ch; margin-top: 4px; color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; }
.settings-form-stack { display: grid; gap: 14px; max-width: 54rem; }
.settings-field { display: grid; gap: 6px; }
.settings-field > label { color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.settings-form-actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; padding-top: 4px; }
.settings-contact-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.settings-contact-value { min-width: 0; padding: 11px 12px; border: 1px solid var(--ui-border); border-radius: 8px; background: color-mix(in srgb, var(--ui-subtle) 48%, var(--ui-surface)); }
.settings-contact-value dt { color: var(--ui-muted); font-size: .75rem; }
.settings-contact-value dd { margin-top: 4px; overflow-wrap: anywhere; color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.settings-sensitive-badge { flex: none; border: 1px solid color-mix(in srgb, #a16207 34%, var(--ui-border)); border-radius: 999px; padding: 4px 8px; color: #854d0e; background: #fefce8; font-size: .7rem; font-weight: 650; }
.dark .settings-sensitive-badge { color: #fde68a; background: #422006; border-color: #854d0e; }
@media (max-width: 560px) {
  .settings-section-heading { display: block; }
  .settings-sensitive-badge { display: inline-flex; margin-top: 10px; }
  .settings-contact-grid { grid-template-columns: 1fr; }
  .settings-form-actions > .ui-button, .settings-form-actions > .ui-button-primary { flex: 1 1 auto; }
}
</style>
