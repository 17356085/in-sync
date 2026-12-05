<template>
  <div class="ui-dialog-layer fixed inset-0 flex items-center justify-center p-3 sm:p-6">
    <div class="absolute inset-0 bg-black/30 motion-safe:transition-opacity motion-safe:duration-300 motion-reduce:transition-none" @click="onClose"></div>
    <div
      ref="dialogPanel"
      class="ui-panel ui-scroll auth-modal"
      :class="{ 'auth-modal--register': authView === 'register' }"
      role="dialog"
      aria-modal="true"
      aria-labelledby="auth-modal-title"
      tabindex="-1"
      @keydown="onDialogKeydown"
    >
      <header class="auth-modal-heading">
        <h2 id="auth-modal-title" ref="dialogTitle" class="auth-modal-title" tabindex="-1">
          <IconSite />
          {{ authView === 'login' ? `登录 ${SITE_NAME}` : `注册 ${SITE_NAME}` }}
        </h2>
        <button type="button" class="ui-icon-button" aria-label="关闭" title="关闭" @click="onClose">
          <UiIcon name="close" />
        </button>
      </header>

      <div class="auth-modal-content">
        <div class="auth-modal-form">
          <AuthLoginForm
            v-if="authView === 'login'"
            :initial-phone="seedPhone"
            :initial-email="seedEmail"
            :code-channels="loginOptions.codeChannels"
            @close="onClose"
            @success="onLoginSuccess"
            @notify="showToast"
            @switch-register="switchAuthView('register')"
            @forgot-password="onForgotPassword"
          />
          <AuthRegisterForm
            v-else
            @close="onClose"
            @notify="showToast"
            @switch-login="switchAuthView('login')"
            @registered="onRegistered"
          />
          <AuthThirdPartyLogin
            :available-providers="loginOptions.oauthProviders"
            :server-confirmed="loginOptionsLoaded"
            @select="notifyThirdParty"
          />
        </div>

        <section v-if="authView === 'login'" class="auth-modal-qr">
          <button
            v-if="compactLayout"
            type="button"
            class="ui-button auth-modal-qr-toggle"
            :aria-expanded="showMobileQr"
            :aria-controls="showMobileQr ? 'auth-modal-qr-content' : undefined"
            @click="showMobileQr = !showMobileQr"
          >
            扫码登录
            <UiIcon :name="showMobileQr ? 'previous' : 'next'" class="rotate-90" />
          </button>
          <h3 v-else class="auth-modal-qr-title">扫码登录</h3>
          <div v-if="!compactLayout || showMobileQr" id="auth-modal-qr-content">
            <AuthQrLogin embedded @close="onClose" @notify="showToast" @success="onLoginSuccess" />
          </div>
        </section>
      </div>
      <div v-if="authView === 'login'" class="auth-modal-decoration" aria-hidden="true"></div>
    </div>
  </div>

  <div v-if="toast" class="ui-panel fixed bottom-4 left-1/2 z-50 -translate-x-1/2 px-3 py-2 text-xs" role="status" aria-live="polite">
    {{ toast }}
  </div>
</template>

<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import AuthLoginForm from './AuthLoginForm.vue'
import IconSite from '@/components/icons/IconSite.vue'
import UiIcon from '@/components/UiIcon.vue'
import AuthQrLogin from './AuthQrLogin.vue'
import AuthRegisterForm from './AuthRegisterForm.vue'
import AuthThirdPartyLogin from './AuthThirdPartyLogin.vue'
import { startOAuthAuthorize } from '@/services/thirdPartyAuth'
import { useAuthStore } from '@/stores/auth'
import type { OAuthProvider } from '@/types'
import { SITE_NAME } from '@/config/brand'
import { getLoginOptions, type LoginOptions } from '@/api/loginOptions'

type AuthView = 'login' | 'register'

const emit = defineEmits<{
  close: []
  success: []
}>()

const authView = ref<AuthView>('login')
const authStore = useAuthStore()
const router = useRouter()
const dialogPanel = ref<HTMLElement | null>(null)
const dialogTitle = ref<HTMLElement | null>(null)
const compactLayoutQuery = typeof window !== 'undefined' ? window.matchMedia?.('(max-width: 767px)') : undefined
const compactLayout = ref(Boolean(compactLayoutQuery?.matches))
const showMobileQr = ref(false)
const loginOptions = ref<LoginOptions>({ codeChannels: [], oauthProviders: [] })
const loginOptionsLoaded = ref(false)
const loginOptionsRequest = new AbortController()
let previousFocus: HTMLElement | null = null
const seedPhone = ref('')
const seedEmail = ref('')
const toast = ref('')
let toastTimer: ReturnType<typeof setTimeout> | null = null
let oauthRequestId = 0

function showToast(message: string): void {
  toast.value = message
  if (toastTimer) clearTimeout(toastTimer)
  toastTimer = setTimeout(() => {
    toast.value = ''
    toastTimer = null
  }, 2000)
}

function switchAuthView(view: AuthView): void {
  authView.value = view
  showMobileQr.value = false
  void nextTick(() => dialogTitle.value?.focus())
}

function syncAuthLayout(): void {
  compactLayout.value = Boolean(compactLayoutQuery?.matches)
}

function onDialogKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    event.preventDefault()
    onClose()
    return
  }
  if (event.key !== 'Tab') return

  const controls = Array.from(dialogPanel.value?.querySelectorAll<HTMLElement>(
    'button:not(:disabled), input:not(:disabled), select:not(:disabled), textarea:not(:disabled), a[href], [tabindex="0"]',
  ) || [])
  const first = controls[0]
  const last = controls[controls.length - 1]
  if (!first) {
    event.preventDefault()
    dialogPanel.value?.focus()
  } else if (event.shiftKey && (document.activeElement === first || document.activeElement === dialogPanel.value || document.activeElement === dialogTitle.value)) {
    event.preventDefault()
    last?.focus()
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault()
    first.focus()
  }
}

function onRegistered(payload: { phone: string; email: string }): void {
  seedPhone.value = payload.phone
  seedEmail.value = payload.email
  switchAuthView('login')
}

function onLoginSuccess(): void {
  emit('success')
  oauthRequestId += 1
  emit('close')
}

function onClose(): void {
  oauthRequestId += 1
  authStore.invalidateAuthOperations()
  emit('close')
}

function onForgotPassword(): void {
  // Release the modal focus trap and pending auth work before navigating. The
  // deferred modal restores focus to the original login trigger as it closes.
  onClose()
  void router?.push({ name: 'auth-password-reset' })
}

async function notifyThirdParty(provider: OAuthProvider): Promise<void> {
  if (!loginOptionsLoaded.value || !loginOptions.value.oauthProviders.includes(provider)) return

  const requestId = ++oauthRequestId
  const generation = authStore.invalidateAuthOperations()
  const result = await startOAuthAuthorize(
    provider,
    window.location.pathname + window.location.search + window.location.hash,
    () => requestId === oauthRequestId && authStore.isAuthGenerationCurrent(generation),
    loginOptions.value.oauthProviders,
  )
  if (requestId !== oauthRequestId || !authStore.isAuthGenerationCurrent(generation)) return
  showToast(result.message)
}

onMounted(() => {
  void getLoginOptions(loginOptionsRequest.signal).then(options => {
    if (!loginOptionsRequest.signal.aborted) {
      loginOptions.value = options
      loginOptionsLoaded.value = true
    }
  }).catch(() => {
    // Password and QR login remain available when the options endpoint is unavailable.
  })
  compactLayoutQuery?.addEventListener?.('change', syncAuthLayout)
  previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
  void nextTick(() => dialogPanel.value?.focus())
})

onBeforeUnmount(() => {
  loginOptionsRequest.abort()
  compactLayoutQuery?.removeEventListener?.('change', syncAuthLayout)
  oauthRequestId += 1
  if (previousFocus?.isConnected) previousFocus.focus()
})
</script>

<style scoped>
.auth-modal {
  position: relative;
  z-index: 10;
  width: min(100%, 48rem);
  max-height: calc(100dvh - 1.5rem);
  overflow: auto;
  border-radius: 14px;
  color: var(--ui-ink);
}

.auth-modal--register { width: min(100%, 35rem); }

.auth-modal-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: .5rem;
  padding: .8rem 1rem .5rem 1.25rem;
}

.auth-modal-title {
  display: flex;
  align-items: center;
  gap: .625rem;
  font-size: 1.125rem;
  font-weight: 700;
}

.auth-modal-title > svg { width: 25px; height: 25px; }
.auth-modal-content { display: grid; gap: .75rem; padding: 0 1rem 1.25rem; }
.auth-modal-form { min-width: 0; }
.auth-modal-qr { min-width: 0; padding: 0 .25rem; text-align: center; }
.auth-modal-qr-toggle { width: 100%; }
.auth-modal-qr-toggle > svg { width: 16px; height: 16px; }
.auth-modal-qr-title { margin: 0 0 1rem; font-size: 1rem; font-weight: 650; }
.auth-modal-decoration { display: none; }

@media (min-width: 768px) {
  .auth-modal { max-height: calc(100dvh - 3rem); }
  .auth-modal-heading { padding: 1.375rem 1.375rem .75rem 2rem; }
  .auth-modal-content { padding: .375rem 2rem 1.75rem; }
  .auth-modal:not(.auth-modal--register) .auth-modal-content {
    grid-template-columns: minmax(12rem, 34%) minmax(0, 1fr);
    gap: 1.75rem;
    align-items: start;
  }
  .auth-modal-form { grid-row: 1; }
  .auth-modal:not(.auth-modal--register) .auth-modal-form { grid-column: 2; }
  .auth-modal-qr {
    grid-column: 1;
    grid-row: 1;
    padding: .625rem 1.5rem .625rem 0;
    border-inline-end: 1px solid var(--ui-border);
  }
}

@media (min-width: 768px) and (min-height: 670px) and (forced-colors: none) {
  .auth-modal:not(.auth-modal--register) .auth-modal-content { padding-bottom: .5rem; }
  .auth-modal-decoration {
    position: relative;
    display: block;
    height: 6.25rem;
    overflow: hidden;
    pointer-events: none;
  }
  .auth-modal-decoration::before,
  .auth-modal-decoration::after {
    position: absolute;
    bottom: 0;
    width: 8.75rem;
    height: 100%;
    background: url('@/assets/images/mascots/mascot-duo-login-corners.webp') no-repeat;
    background-size: auto 8.75rem;
    content: '';
  }
  .auth-modal-decoration::before { left: .75rem; background-position: left bottom; }
  .auth-modal-decoration::after { right: .75rem; background-position: right bottom; }
  .dark .auth-modal-decoration { opacity: .82; }
}
</style>
