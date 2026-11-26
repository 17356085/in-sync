<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { useUIStore } from '@/stores/ui'
import { getMyProfile, updateMyProfile } from '@/api/settings'
import { uploadImage } from '@/api/uploads'
import { useAuthStore } from '@/stores/auth'
import { normalizeImageUrl } from '@/utils/image'
import MarkdownTextareaEditor from '@/components/MarkdownTextareaEditor.vue'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'
import type { Id, ProfileUpdatedDetail, UserProfile } from '@/types'
import type { UploadImageResponse } from '@/api/uploads'

interface ProfileForm extends UserProfile {
  username?: string
}

interface SessionContext {
  token: string
  epoch: number
  ownerId: Id | null
}

interface SaveProfileOptions {
  context?: SessionContext
}

const PROFILE_FIELDS = ['nickname', 'bio', 'homepageUrl', 'location', 'avatarUrl'] as const
type ProfileField = typeof PROFILE_FIELDS[number]

const EMPTY_PROFILE: ProfileForm = {
  nickname: '',
  bio: '',
  homepageUrl: '',
  location: '',
  avatarUrl: '',
}

const uiStore = useUIStore()
const { dynamicBackgroundEnabled, communityIllustrationsEnabled } = storeToRefs(uiStore)
const { setDynamicBackgroundEnabled, setCommunityIllustrationsEnabled } = uiStore

const profile = ref<ProfileForm>({ ...EMPTY_PROFILE })
const profileBaseline = ref(profileSnapshot(profile.value))
const profileLoading = ref(false)
const profileLoaded = ref(false)
const profileLoadError = ref('')
const profileSaving = ref(false)
const avatarUploading = ref(false)
const avatarProgress = ref(0)
const avatarPreviewUrl = ref('')
const avatarUploadError = ref('')
const profileSaveMessage = ref('')
const profileSaveError = ref(false)
const bioUploading = ref(false)
const bioUploadProgress = ref(0)
const bioUploadError = ref('')
const bioMax = 1000

const authStore = useAuthStore()
const { token, user } = storeToRefs(authStore)

let disposed = false
let sessionEpoch = 0
let profileLoadSeq = 0
let profileSaveSeq = 0
let avatarUploadSeq = 0
let bioUploadSeq = 0
let reloadTimer: ReturnType<typeof setTimeout> | null = null
let profileSaveMessageTimer: ReturnType<typeof setTimeout> | null = null
let observedToken = ''
let observedStoredToken = ''
let observedOwnerKey: string | null = null

const emit = defineEmits<{
  'dirty-change': [dirty: boolean]
}>()

function profileSnapshot(value: Partial<ProfileForm>): string {
  return JSON.stringify({
    nickname: String(value.nickname || ''),
    bio: String(value.bio || ''),
    homepageUrl: String(value.homepageUrl || ''),
    location: String(value.location || ''),
    avatarUrl: String(value.avatarUrl || ''),
  })
}

function normalizeProfile(value: Partial<ProfileForm> | null | undefined): ProfileForm {
  return {
    ...EMPTY_PROFILE,
    nickname: String(value?.nickname || ''),
    bio: String(value?.bio || ''),
    homepageUrl: String(value?.homepageUrl || ''),
    location: String(value?.location || ''),
    avatarUrl: String(value?.avatarUrl || ''),
    ...(value?.username ? { username: String(value.username) } : {}),
  }
}

const profileDirty = computed(() => profileSnapshot(profile.value) !== profileBaseline.value)
watch(profileDirty, (dirty) => {
  emit('dirty-change', dirty)
}, { immediate: true })

watch(() => profile.value.bio, (val) => {
  const s = String(val || '')
  if (s.length > bioMax) {
    profile.value.bio = s.slice(0, bioMax)
  }
})

function getErrorMessage(error: unknown, fallback: string): string {
  const value = error as { response?: { data?: { message?: string } }; message?: string } | null | undefined
  return value?.response?.data?.message || value?.message || fallback
}

function onDynamicBackgroundChange(event: Event): void {
  const target = event.target as HTMLInputElement | null
  setDynamicBackgroundEnabled(!!target?.checked)
}

function onCommunityIllustrationsChange(event: Event): void {
  const target = event.target as HTMLInputElement | null
  setCommunityIllustrationsEnabled(!!target?.checked)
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

function currentOwnerId(): Id | null {
  return normalizeId(user.value?.id ?? user.value?.userId)
}

function currentToken(): string {
  return String(token.value || '').trim()
}

function storedToken(): string {
  return String(getStoredAccessToken() || '').trim()
}

function captureSession(): SessionContext | null {
  const accessToken = currentToken()
  if (!hasRealToken(accessToken) || accessToken !== storedToken()) return null
  return { token: accessToken, epoch: sessionEpoch, ownerId: currentOwnerId() }
}

function sameOwner(expected: Id | null, actual: Id | null): boolean {
  // Header hydration fills in an identity after a token-only session starts.
  // Keeping an unknown owner current lets that same-token hydration complete.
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

function clearProfileSaveMessageTimer(): void {
  if (profileSaveMessageTimer !== null) {
    clearTimeout(profileSaveMessageTimer)
    profileSaveMessageTimer = null
  }
}

function setProfileSaveMessage(message: string, isError = false): void {
  if (disposed) return
  clearProfileSaveMessageTimer()
  profileSaveError.value = isError
  profileSaveMessage.value = message
  const messageEpoch = sessionEpoch
  profileSaveMessageTimer = setTimeout(() => {
    profileSaveMessageTimer = null
    if (disposed || messageEpoch !== sessionEpoch) return
    profileSaveMessage.value = ''
    profileSaveError.value = false
  }, isError ? 4000 : 3000)
}

function invalidateOperations(): void {
  profileLoadSeq += 1
  profileSaveSeq += 1
  avatarUploadSeq += 1
  bioUploadSeq += 1
  sessionEpoch += 1
}

function resetProfileStateForSession(): void {
  invalidateOperations()
  profile.value = { ...EMPTY_PROFILE }
  profileBaseline.value = profileSnapshot(profile.value)
  profileLoading.value = false
  profileLoaded.value = false
  profileLoadError.value = ''
  profileSaving.value = false
  avatarUploading.value = false
  avatarProgress.value = 0
  avatarPreviewUrl.value = ''
  avatarUploadError.value = ''
  bioUploading.value = false
  bioUploadProgress.value = 0
  bioUploadError.value = ''
  clearProfileSaveMessageTimer()
  profileSaveMessage.value = ''
  profileSaveError.value = false
}

function scheduleProfileReload(): void {
  if (disposed || reloadTimer !== null) return
  reloadTimer = setTimeout(() => {
    reloadTimer = null
    if (!disposed && captureSession()) void loadProfile()
  }, 0)
}

function observeSessionChange(): boolean {
  const nextToken = currentToken()
  const nextStoredToken = storedToken()
  const nextOwnerKey = idKey(currentOwnerId())
  const tokenChanged = nextToken !== observedToken || nextStoredToken !== observedStoredToken
  const sameTokenHydration = !tokenChanged && observedOwnerKey === null && nextOwnerKey !== null
  const ownerChanged = !sameTokenHydration && nextOwnerKey !== observedOwnerKey
  observedToken = nextToken
  observedStoredToken = nextStoredToken
  observedOwnerKey = nextOwnerKey
  return tokenChanged || ownerChanged
}

function handleSessionSignal(): void {
  if (disposed || !observeSessionChange()) return
  resetProfileStateForSession()
  scheduleProfileReload()
}

function forceAuthSessionSignal(): void {
  if (disposed) return
  if (reloadTimer !== null) {
    clearTimeout(reloadTimer)
    reloadTimer = null
  }
  resetProfileStateForSession()
  scheduleProfileReload()
}

async function uploadBioImage(file: File): Promise<string> {
  bioUploadError.value = ''
  if (!profileLoaded.value) {
    bioUploadError.value = profileLoadError.value || '资料尚未加载成功，请重试后再上传图片'
    return ''
  }
  if (profileSaving.value || avatarUploading.value || bioUploading.value) return ''

  const context = captureSession()
  if (!context) {
    bioUploadError.value = '请登录后再上传图片'
    return ''
  }

  const sequence = ++bioUploadSeq
  bioUploading.value = true
  bioUploadProgress.value = 0
  try {
    const { url, path } = await uploadImage(file, context.token, (progress) => {
      if (isCurrentOperation(context, sequence, bioUploadSeq)) {
        bioUploadProgress.value = Number.isFinite(progress) ? Math.max(0, Math.min(100, progress)) : 0
      }
    })
    if (!isCurrentOperation(context, sequence, bioUploadSeq)) return ''
    const normalizedUrl = normalizeImageUrl(url || path || '')
    if (!normalizedUrl) {
      bioUploadError.value = '图片上传未返回有效地址'
    }
    return normalizedUrl
  } catch (error: unknown) {
    if (!isCurrentOperation(context, sequence, bioUploadSeq)) return ''
    bioUploadError.value = getErrorMessage(error, '图片上传失败')
    return ''
  } finally {
    if (isCurrentOperation(context, sequence, bioUploadSeq)) {
      bioUploading.value = false
      bioUploadProgress.value = 0
    }
  }
}

async function loadProfile(): Promise<void> {
  const sequence = ++profileLoadSeq
  const context = captureSession()
  if (!context) {
    if (!disposed && sequence === profileLoadSeq) {
      profileLoading.value = false
      profileLoaded.value = false
      profileLoadError.value = '请登录后再加载资料'
    }
    return
  }

  profileLoading.value = true
  profileLoadError.value = ''
  try {
    const data = await getMyProfile()
    if (!isCurrentOperation(context, sequence, profileLoadSeq)) return
    if (!data || typeof data !== 'object' || Object.keys(data).length === 0) throw new Error('资料数据为空，请稍后重试')
    const responseOwner = normalizeId(data.id ?? data.userId)
    if (context.ownerId !== null && responseOwner !== null && idKey(context.ownerId) !== idKey(responseOwner)) {
      throw new Error('资料响应与当前账号不匹配，请重试')
    }
    profile.value = normalizeProfile(data)
    profileBaseline.value = profileSnapshot(profile.value)
    avatarPreviewUrl.value = normalizeImageUrl(profile.value.avatarUrl || '')
    profileLoaded.value = true
  } catch (error: unknown) {
    if (!isCurrentOperation(context, sequence, profileLoadSeq)) return
    profileLoaded.value = false
    profileLoadError.value = getErrorMessage(error, '资料加载失败，请重试')
  } finally {
    if (isCurrentOperation(context, sequence, profileLoadSeq)) profileLoading.value = false
  }
}

function profilePayload(value: Partial<ProfileForm>): Record<ProfileField, string> {
  return {
    nickname: String(value.nickname || ''),
    bio: String(value.bio || ''),
    homepageUrl: String(value.homepageUrl || ''),
    location: String(value.location || ''),
    avatarUrl: String(value.avatarUrl || ''),
  }
}

function mergeProfileAfterSave(
  server: ProfileForm,
  current: ProfileForm,
  submitted: Record<ProfileField, string>,
): ProfileForm {
  const merged: Partial<ProfileForm> = { ...server }
  PROFILE_FIELDS.forEach((field) => {
    if (String(current[field] || '') !== submitted[field]) merged[field] = String(current[field] || '')
  })
  return normalizeProfile(merged)
}

function profileUpdatedDetail(data: Partial<ProfileForm> | null | undefined, server: ProfileForm, context: SessionContext): ProfileUpdatedDetail | null {
  const id = normalizeId(data?.id ?? data?.userId ?? context.ownerId)
  if (id === null) return null
  const detail: ProfileUpdatedDetail = {
    id,
    nickname: server.nickname,
    avatarUrl: server.avatarUrl,
  }
  if (typeof server.username === 'string') detail.username = server.username
  const userId = normalizeId(data?.userId)
  if (userId !== null) detail.userId = userId
  return detail
}

async function saveProfile(options: SaveProfileOptions = {}): Promise<boolean> {
  if (!profileLoaded.value) {
    setProfileSaveMessage(profileLoadError.value || '资料加载失败，请重试后再保存', true)
    return false
  }
  if (profileSaving.value) return false
  if (bioUploading.value || avatarUploading.value) return false

  const context = options.context || captureSession()
  if (!context || !isCurrentSession(context)) {
    setProfileSaveMessage('请登录后再保存资料', true)
    return false
  }

  const sequence = ++profileSaveSeq
  const submitted = profilePayload(profile.value)
  profileSaving.value = true
  clearProfileSaveMessageTimer()
  profileSaveMessage.value = ''
  profileSaveError.value = false
  try {
    const data = await updateMyProfile(submitted)
    if (!isCurrentOperation(context, sequence, profileSaveSeq)) return false
    if (!data || typeof data !== 'object') throw new Error('保存结果为空，请稍后重试')
    const server = normalizeProfile({ ...profile.value, ...submitted, ...data })
    const current = normalizeProfile(profile.value)
    profile.value = mergeProfileAfterSave(server, current, submitted)
    profileBaseline.value = profileSnapshot(server)
    avatarPreviewUrl.value = normalizeImageUrl(profile.value.avatarUrl || '')
    const serverId = normalizeId(data.id ?? data.userId)
    const serverUsername = typeof data.username === 'string' ? data.username.trim() : ''
    if (context.ownerId === null && serverId !== null && serverUsername) {
      authStore.hydrateCurrentUser({ ...data, id: serverId, username: serverUsername }, context.token)
    }
    const detail = profileUpdatedDetail(data, server, context)
    if (detail) {
      try {
        window.dispatchEvent(new CustomEvent('profile-updated', { detail }))
      } catch {}
    }
    setProfileSaveMessage('保存成功')
    return true
  } catch (error: unknown) {
    if (!isCurrentOperation(context, sequence, profileSaveSeq)) return false
    setProfileSaveMessage(getErrorMessage(error, '保存失败'), true)
    return false
  } finally {
    if (isCurrentOperation(context, sequence, profileSaveSeq)) profileSaving.value = false
  }
}

async function onAvatarSelected(event: Event): Promise<void> {
  const target = event.target as HTMLInputElement | null
  if (profileSaving.value || avatarUploading.value || bioUploading.value) return
  avatarUploadError.value = ''
  let context: SessionContext | null = null
  let uploadSequence = 0
  try {
    const file = target?.files?.[0]
    if (!file) return
    if (!profileLoaded.value) {
      avatarUploadError.value = profileLoadError.value || '资料加载失败，请重试后再上传头像'
      return
    }
    if (!file.type.startsWith('image/')) {
      avatarUploadError.value = '请上传图片文件'
      return
    }
    if (file.size > 2 * 1024 * 1024) {
      avatarUploadError.value = '图片过大（>2MB），请压缩后再试'
      return
    }

    context = captureSession()
    if (!context) {
      avatarUploadError.value = '请登录后再上传头像'
      return
    }

    uploadSequence = ++avatarUploadSeq
    const profileAtUploadStart = normalizeProfile(profile.value)
    avatarUploading.value = true
    avatarProgress.value = 0
    const uploadContext = context
    const response: UploadImageResponse = await uploadImage(file, uploadContext.token, (progress) => {
      if (isCurrentOperation(uploadContext, uploadSequence, avatarUploadSeq)) {
        avatarProgress.value = Number.isFinite(progress) ? Math.max(0, Math.min(100, progress)) : 0
      }
    })
    if (!isCurrentOperation(uploadContext, uploadSequence, avatarUploadSeq)) return
    const url = response?.url || response?.path || ''
    if (!url) {
      avatarUploadError.value = '头像上传未返回有效地址'
      return
    }
    const current = normalizeProfile(profile.value)
    profile.value = normalizeProfile({ ...profileAtUploadStart, ...current, avatarUrl: String(url) })
    avatarPreviewUrl.value = normalizeImageUrl(String(url))
    avatarUploading.value = false
    await saveProfile({ context: uploadContext })
  } catch (error: unknown) {
    if (context && isCurrentOperation(context, uploadSequence, avatarUploadSeq)) {
      avatarUploadError.value = getErrorMessage(error, '头像上传失败')
    }
  } finally {
    // A stale upload must not clear the next account's progress or flags.
    if (context && isCurrentOperation(context, uploadSequence, avatarUploadSeq)) {
      avatarUploading.value = false
      avatarProgress.value = 0
      if (target) target.value = ''
    }
  }
}

function onAuthStateChanged(): void {
  if (disposed) return
  // Identity hydration changes the user without emitting an auth event.
  // An explicit auth event starts a new context even if its token is reused.
  observeSessionChange()
  forceAuthSessionSignal()
}

watch(
  [() => currentToken(), () => storedToken(), () => idKey(currentOwnerId())],
  () => handleSessionSignal(),
  { flush: 'sync' },
)

onMounted(() => {
  observedToken = currentToken()
  observedStoredToken = storedToken()
  observedOwnerKey = idKey(currentOwnerId())
  window.addEventListener('auth-state-changed', onAuthStateChanged)
  void loadProfile()
})

onBeforeUnmount(() => {
  disposed = true
  if (reloadTimer !== null) {
    clearTimeout(reloadTimer)
    reloadTimer = null
  }
  clearProfileSaveMessageTimer()
  invalidateOperations()
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
})
</script>

<template>
  <div class="settings-tab-content">
    <div v-if="profileLoadError" role="alert" aria-live="assertive" class="ui-error settings-inline-error">
      <span>{{ profileLoadError }}</span>
      <button type="button" class="ui-button self-start px-3 py-1.5 text-xs sm:self-auto" :disabled="profileLoading" @click="loadProfile">
        {{ profileLoading ? '重试中...' : '重试' }}
      </button>
    </div>

    <div v-if="profileLoading && !profileLoaded" class="ui-muted text-sm" role="status" aria-live="polite">正在加载资料...</div>

    <section class="settings-section" aria-labelledby="settings-profile-basic-title">
      <div class="settings-section-heading">
        <div>
          <h2 id="settings-profile-basic-title">基本资料</h2>
          <p>这些信息会出现在你的公开个人主页和社区互动中。</p>
        </div>
      </div>
      <fieldset :disabled="!profileLoaded || profileLoading" class="settings-form-stack">
        <legend class="sr-only">基本资料</legend>
        <div class="profile-avatar-row">
          <div class="profile-avatar-preview">
            <template v-if="avatarPreviewUrl">
              <img :src="avatarPreviewUrl" alt="头像预览" />
            </template>
            <template v-else>
              <div class="profile-avatar-fallback">
                {{ String(profile.nickname || 'U').slice(0, 1).toUpperCase() }}
              </div>
            </template>
            <div class="profile-avatar-copy">
              <div>{{ profile.nickname || profile.username || '未设置昵称' }}</div>
              <div v-if="avatarUploading" role="status" aria-live="polite">上传中 {{ avatarProgress }}%</div>
            </div>
          </div>
          <label for="settings-profile-avatar" class="ui-button profile-avatar-action">
            更换头像
            <input id="settings-profile-avatar" type="file" accept="image/*" class="hidden" :disabled="profileSaving || avatarUploading || bioUploading || !profileLoaded || profileLoading" @change="onAvatarSelected" />
          </label>
        </div>
        <p v-if="avatarUploadError" id="settings-profile-avatar-error" role="alert" aria-live="assertive" class="text-xs text-red-600 dark:text-red-400">{{ avatarUploadError }}</p>

        <div class="profile-field-grid">
          <div class="settings-field">
            <label for="settings-profile-nickname">昵称</label>
            <input id="settings-profile-nickname" v-model="profile.nickname" class="ui-field text-sm" placeholder="昵称" />
          </div>
          <div class="settings-field">
            <label for="settings-profile-homepage">主页链接</label>
            <input id="settings-profile-homepage" v-model="profile.homepageUrl" class="ui-field text-sm" placeholder="https://..." />
          </div>
          <div class="settings-field">
            <label for="settings-profile-location">所在地</label>
            <input id="settings-profile-location" v-model="profile.location" class="ui-field text-sm" placeholder="城市" />
          </div>
        </div>
        <div class="settings-field profile-bio-field">
          <div class="profile-bio-heading">
            <span class="profile-bio-label">个人简介</span>
            <span class="ui-muted">字数：{{ String(profile.bio || '').length }}/{{ bioMax }}</span>
          </div>
          <MarkdownTextareaEditor
            v-model="profile.bio"
            :rows="10"
            :max-length="bioMax"
            :uploading="bioUploading"
            :upload-progress="bioUploadProgress"
            :upload-image="uploadBioImage"
            :preview-default-collapsed="true"
            :mobile-preview-exclusive="true"
            placeholder="介绍一下自己吧，支持 Markdown"
            preview-label="简介预览"
          />
          <p v-if="bioUploadError" id="settings-profile-bio-upload-error" role="alert" aria-live="assertive" class="mt-2 text-xs text-red-600 dark:text-red-400">{{ bioUploadError }}</p>
        </div>
      </fieldset>
      <div class="settings-form-actions">
        <span v-if="profileSaveMessage" role="status" aria-live="polite" :class="['text-xs sm:mr-auto', profileSaveError ? 'text-red-600 dark:text-red-400' : 'text-emerald-700 dark:text-emerald-300']">{{ profileSaveMessage }}</span>
        <button
          type="button"
          class="ui-button-primary"
          :disabled="profileSaving || avatarUploading || bioUploading || !profileLoaded || profileLoading"
          @click="saveProfile()"
        >
          {{ profileSaving ? '保存中...' : '保存资料' }}
        </button>
      </div>
    </section>

    <section class="settings-section settings-section-last" aria-labelledby="settings-profile-display-title">
      <div class="settings-section-heading">
        <div>
          <h2 id="settings-profile-display-title">显示偏好</h2>
          <p>只影响你自己的设备，不会改变其他人的浏览体验。</p>
        </div>
      </div>
      <label for="settings-profile-dynamic-background" class="settings-toggle-row">
        <span>
          <span class="settings-toggle-title">动态背景效果</span>
          <span class="settings-toggle-help">在支持的设备上显示轻微的背景动效。</span>
        </span>
        <input id="settings-profile-dynamic-background" type="checkbox" :checked="dynamicBackgroundEnabled" @change="onDynamicBackgroundChange" />
      </label>
      <label for="settings-profile-community-illustrations" class="settings-toggle-row">
        <span>
          <span class="settings-toggle-title">社区背景插画</span>
          <span class="settings-toggle-help">在宽屏的社区浏览页显示淡色插画。</span>
        </span>
        <input id="settings-profile-community-illustrations" type="checkbox" :checked="communityIllustrationsEnabled" @change="onCommunityIllustrationsChange" />
      </label>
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
.settings-form-stack { display: grid; gap: 14px; }
.settings-field { display: grid; gap: 6px; min-width: 0; }
.settings-field > label { color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.settings-form-actions { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px; padding-top: 4px; }
.profile-avatar-row { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.profile-avatar-preview { display: flex; min-width: 0; align-items: center; gap: 12px; }
.profile-avatar-preview img, .profile-avatar-fallback { width: 64px; height: 64px; border: 1px solid var(--ui-border); border-radius: 999px; object-fit: cover; }
.profile-avatar-fallback { display: flex; align-items: center; justify-content: center; color: var(--ui-muted); background: var(--ui-subtle); font-size: 1.25rem; font-weight: 700; }
.profile-avatar-copy { min-width: 0; color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.profile-avatar-copy [role='status'] { margin-top: 4px; color: var(--ui-muted); font-size: .75rem; font-weight: 400; }
.profile-avatar-action { flex: none; cursor: pointer; font-size: .75rem; }
.profile-field-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.profile-bio-field { grid-column: 1 / -1; }
.profile-bio-heading { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; }
.profile-bio-label { color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.profile-bio-heading > span { font-size: .75rem; }
.settings-toggle-row { display: flex; align-items: center; justify-content: space-between; gap: 16px; min-height: 56px; padding: 12px 14px; border: 1px solid var(--ui-border); border-radius: 8px; background: color-mix(in srgb, var(--ui-subtle) 42%, var(--ui-surface)); cursor: pointer; }
.settings-toggle-title { display: block; color: var(--ui-ink); font-size: .875rem; font-weight: 650; }
.settings-toggle-help { display: block; margin-top: 3px; color: var(--ui-muted); font-size: .75rem; }
.settings-toggle-row input { width: 1.1rem; height: 1.1rem; flex: none; accent-color: var(--ui-accent); }
@media (max-width: 560px) {
  .profile-avatar-row { align-items: flex-start; flex-direction: column; }
  .profile-avatar-action { width: 100%; }
  .profile-field-grid { grid-template-columns: 1fr; }
  .profile-bio-field { grid-column: auto; }
  .settings-form-actions > .ui-button, .settings-form-actions > .ui-button-primary { flex: 1 1 auto; }
}
@media (min-width: 960px) {
  .profile-field-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}
</style>
