<template>
  <div :class="{ 'settings-mobile-hidden': isSettingsRoute, 'chat-open': isOpen }" class="chat-widget fixed bottom-4 right-4 flex flex-col items-end">
    <section
      v-if="isOpen"
      class="chat-window ui-panel mb-4 flex flex-col overflow-hidden"
      role="dialog"
      aria-labelledby="ai-chat-title"
      aria-describedby="ai-chat-description"
      tabindex="-1"
      @keydown.esc.stop.prevent="close"
    >
      <header class="chat-window__header">
        <div class="chat-window__heading">
          <span class="chat-window__mark" aria-hidden="true"><UiIcon name="activity" /></span>
          <h2 id="ai-chat-title" class="chat-window__title">同频助手</h2>
        </div>
        <button
          type="button"
          class="ui-icon-button chat-window__close"
          ref="closeButtonRef"
          aria-label="关闭同频助手"
          title="关闭同频助手"
          data-testid="chat-close"
          @click="close"
        >
          <UiIcon name="close" />
          <span class="sr-only">关闭同频助手</span>
        </button>
      </header>

      <div ref="msgListRef" class="chat-messages ui-scroll" role="log" aria-live="polite">
        <div
          v-for="(msg, idx) in history"
          :key="idx"
          class="chat-message"
          :class="msg.role === 'user' ? 'chat-message--user' : 'chat-message--assistant'"
        >
          <span v-if="msg.role === 'assistant'" class="chat-message__mark" aria-hidden="true"><UiIcon name="activity" /></span>
          <div class="chat-message__body">
            <span class="sr-only">{{ msg.role === 'assistant' ? '同频助手' : '你' }}</span>
            <div class="chat-message__bubble">{{ msg.content }}</div>
          </div>
        </div>

        <div v-if="isTyping" class="chat-message chat-message--assistant" role="status" aria-label="同频助手正在生成回复">
          <span class="chat-message__mark" aria-hidden="true"><UiIcon name="activity" /></span>
          <div class="chat-message__body">
            <div class="chat-message__bubble chat-message__bubble--typing"><span aria-hidden="true">···</span><span class="sr-only">正在生成回复</span></div>
          </div>
        </div>
      </div>

      <form class="chat-composer" @submit.prevent="send">
        <label class="sr-only" for="ai-chat-message">聊天消息</label>
        <div class="chat-composer__row">
          <input
            id="ai-chat-message"
            ref="chatInputRef"
            v-model="inputMsg"
            type="text"
            :placeholder="isGuest ? '登录后可发消息' : '输入消息…'"
            class="ui-field chat-composer__input"
            aria-label="聊天消息"
            :disabled="isGuest || isTyping"
          />
          <button
            v-if="!isGuest"
            type="submit"
            class="ui-button-primary chat-composer__send"
            aria-label="发送消息"
            title="发送消息"
            data-testid="chat-send"
            :disabled="!inputMsg.trim() || isTyping"
          >
            <UiIcon name="send" />
            <span class="sr-only">发送消息</span>
          </button>
          <button
            v-else
            type="button"
            class="ui-button-primary chat-composer__login"
            aria-label="登录后使用同频助手"
            data-testid="chat-login"
            @click="requestLogin"
          >
            登录
          </button>
          <button
            v-if="isTyping"
            type="button"
            class="ui-button chat-composer__stop"
            aria-label="停止生成"
            data-testid="chat-stop"
            @click="stop"
          >
            停止生成
          </button>
        </div>
        <p id="ai-chat-description" class="chat-composer__disclaimer">
          AI 生成的回答可能有误。
        </p>
      </form>
    </section>

    <button
      v-if="!isOpen"
      type="button"
      class="chat-launcher ui-icon-button"
      title="打开同频助手"
      aria-label="打开同频助手"
      data-testid="chat-launcher"
      @click="openFromLauncher"
    >
      <UiIcon name="activity" />
      <span class="sr-only">打开同频助手</span>
    </button>
  </div>
</template>

<style scoped>
.chat-widget { z-index: var(--ui-z-floating); }
.chat-window {
  width: min(380px, calc(100vw - 32px));
  height: min(520px, calc(100dvh - 144px));
  color: var(--ui-ink);
  box-shadow: 0 16px 36px color-mix(in srgb, var(--ui-ink) 12%, transparent);
}
.chat-window__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border-bottom: 1px solid var(--ui-border);
  background: color-mix(in srgb, var(--ui-accent-soft) 44%, var(--ui-surface));
}
.chat-window__heading { display: flex; min-width: 0; align-items: center; gap: 10px; }
.chat-window__mark,
.chat-message__mark {
  display: inline-grid;
  width: 32px;
  height: 32px;
  flex: 0 0 auto;
  place-items: center;
  border: 1px solid color-mix(in srgb, var(--ui-accent) 28%, var(--ui-border));
  border-radius: 9px;
  background: var(--ui-accent-soft);
  color: var(--ui-accent);
}
.chat-window__mark :deep(svg), .chat-message__mark :deep(svg) { width: 18px; height: 18px; }
.chat-window__title { margin: 0; color: var(--ui-ink); font-size: .95rem; font-weight: 700; line-height: 1.35; }
.chat-window__close { color: var(--ui-muted); }
.chat-messages {
  display: flex;
  min-height: 0;
  flex: 1;
  flex-direction: column;
  gap: 14px;
  overflow-y: auto;
  padding: 16px;
  background: color-mix(in srgb, var(--ui-subtle) 36%, var(--ui-surface));
}
.chat-message { display: flex; max-width: 92%; align-items: flex-start; gap: 8px; }
.chat-message--user { align-self: flex-end; justify-content: flex-end; }
.chat-message--user .chat-message__body { align-items: flex-end; }
.chat-message__body { display: flex; min-width: 0; flex-direction: column; align-items: flex-start; gap: 3px; }
.chat-message__bubble {
  padding: 9px 12px;
  border: 1px solid var(--ui-border);
  border-radius: 12px;
  background: var(--ui-surface);
  color: var(--ui-ink);
  font-size: .875rem;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.chat-message--assistant .chat-message__bubble { border-top-left-radius: 4px; }
.chat-message--user .chat-message__bubble {
  border-color: transparent;
  border-top-right-radius: 4px;
  background: var(--ui-primary);
  color: #fff;
}
.chat-message__bubble--typing { color: var(--ui-muted); letter-spacing: .18em; }
.chat-composer { padding: 12px; border-top: 1px solid var(--ui-border); background: var(--ui-surface); }
.chat-composer__row { display: flex; align-items: center; gap: 8px; }
.chat-composer__input { flex: 1 1 auto; }
.chat-composer__send, .chat-composer__login, .chat-composer__stop { flex: 0 0 auto; white-space: nowrap; }
.chat-composer__send :deep(svg) { width: 17px; height: 17px; }
.chat-composer__disclaimer { margin: 6px 0 0; color: var(--ui-muted); text-align: center; font-size: .68rem; line-height: 1.45; }
.chat-launcher {
  width: 48px;
  height: 48px;
  color: var(--ui-accent);
  background: color-mix(in srgb, var(--ui-surface) 88%, var(--ui-accent-soft));
  border-color: var(--ui-border);
  box-shadow: 0 8px 18px color-mix(in srgb, var(--ui-ink) 10%, transparent);
  opacity: .88;
}
.chat-launcher:hover { opacity: 1; background: var(--ui-accent-soft); color: var(--ui-accent); }
.chat-launcher :deep(svg) { width: 22px; height: 22px; }
@media (max-width: 1023px) {
  .chat-launcher { display: none; }
  /* Leave room for the fixed 64px navigation and its safe-area padding. */
  .chat-widget.chat-open {
    inset-inline: 12px;
    bottom: calc(76px + env(safe-area-inset-bottom, 0px) + var(--mobile-viewport-bottom, 0px));
  }
  /* App hides the navigation while a text field owns the keyboard. */
  :global(.community-app.mobile-input-active) .chat-widget.chat-open {
    bottom: calc(12px + var(--mobile-viewport-bottom, 0px));
  }
  .chat-window { width: 100%; margin-bottom: 0; height: min(560px, calc(var(--mobile-viewport-height, 100dvh) - 88px)); }
}

/* Settings controls stay reachable on phones and tablets; chat remains available elsewhere. */
@media (max-width: 1023px) {
  .settings-mobile-hidden { display: none !important; }
}
</style>

<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { createChatStream } from '@/api/ai'
import type { AiChatMessage, ChatStreamHandle } from '@/api/ai'
import { useAuthStore } from '@/stores/auth'
import { getStoredAccessToken, hasRealToken } from '@/utils/authStorage'

const route = useRoute()
const authStore = useAuthStore()
const isSettingsRoute = computed(() => route.path === '/settings' || route.path.startsWith('/settings/'))
const isOpen = ref(false)
const inputMsg = ref('')
const isTyping = ref(false)
const msgListRef = ref<HTMLElement | null>(null)
const streamHandle = ref<ChatStreamHandle | null>(null)
const chatInputRef = ref<HTMLInputElement | null>(null)
const closeButtonRef = ref<HTMLButtonElement | null>(null)
let opener: HTMLElement | null = null
let disposed = false

const WELCOME_MESSAGE = '想梳理什么问题？'
type OwnerKey = string | null

interface ActorContext {
  memoryToken: string
  persistedToken: string
  ownerKey: OwnerKey
}

interface ChatRequest {
  epoch: number
  context: ActorContext
  messages: AiChatMessage[]
  handle: ChatStreamHandle | null
  active: boolean
  replyIndex: number
  currentReply: string
}

const history = ref<AiChatMessage[]>([
  { role: 'assistant', content: WELCOME_MESSAGE }
])

let actorEpoch = 0
let actorContext = readActorContext()
const contextVersion = ref(0)
let activeRequest: ChatRequest | null = null

function normalizeToken(value: unknown): string {
  return typeof value === 'string' ? value : ''
}

function readOwnerKey(value: unknown): OwnerKey {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) return null
  const record = value as { id?: unknown; userId?: unknown }
  const id = record.id ?? record.userId
  if (typeof id === 'number' && Number.isSafeInteger(id) && id > 0) return `id:${id}`
  if (typeof id === 'string' && /^[1-9]\d*$/.test(id.trim())) return `id:${id.trim()}`
  return null
}

function readActorContext(): ActorContext {
  return {
    memoryToken: normalizeToken(authStore.token),
    persistedToken: getStoredAccessToken(),
    ownerKey: readOwnerKey(authStore.user),
  }
}

function sameRequestContext(left: ActorContext, right: ActorContext): boolean {
  if (!sameTokenPair(left, right)) return false
  // Identity hydration confirms the owner for the same token. It must not
  // invalidate a request that started while the store was still unknown.
  return left.ownerKey === right.ownerKey || (left.ownerKey === null && right.ownerKey !== null)
}

function sameTokenPair(left: ActorContext, right: ActorContext): boolean {
  return left.memoryToken === right.memoryToken && left.persistedToken === right.persistedToken
}

function isIdentityHydration(previous: ActorContext, next: ActorContext): boolean {
  return sameTokenPair(previous, next) && previous.ownerKey === null && next.ownerKey !== null
}

function invalidateRequest(request: ChatRequest | null): void {
  if (!request) return
  request.active = false
  if (activeRequest === request) {
    activeRequest = null
    if (streamHandle.value === request.handle) streamHandle.value = null
  }
}

function resetChatState(): void {
  const request = activeRequest
  const handle = request?.handle || streamHandle.value
  if (request) invalidateRequest(request)
  else streamHandle.value = null
  // Invalidate and clear every visible state before invoking cancel(). A
  // transport may call its callbacks synchronously while it is being stopped.
  isTyping.value = false
  inputMsg.value = ''
  history.value = [{ role: 'assistant', content: WELCOME_MESSAGE }]
  isOpen.value = false
  opener = null
  handle?.cancel()
}

function syncActorContext(forceBoundary = false): void {
  const next = readActorContext()
  const tokenChanged = !sameTokenPair(actorContext, next)
  const ownerChanged = actorContext.ownerKey !== next.ownerKey
  const changed = tokenChanged || ownerChanged
  if (!changed && !forceBoundary) return

  const preserveHydration = !forceBoundary && isIdentityHydration(actorContext, next)
  actorContext = next
  contextVersion.value += 1
  if (!preserveHydration && (forceBoundary || tokenChanged || ownerChanged)) {
    actorEpoch += 1
    resetChatState()
  }
}

const isGuest = computed(() => {
  // The version keeps storage drift visible after an auth event or an
  // explicit send/callback guard synchronizes the context.
  void contextVersion.value
  const current = readActorContext()
  return !hasRealToken(current.memoryToken) || current.memoryToken !== current.persistedToken
})

function isCurrentRequest(request: ChatRequest): boolean {
  if (disposed || !request.active || activeRequest !== request || request.epoch !== actorEpoch) return false
  syncActorContext()
  if (disposed || !request.active || activeRequest !== request || request.epoch !== actorEpoch) return false
  return sameRequestContext(request.context, actorContext)
    && actorContext.memoryToken === actorContext.persistedToken
}

function snapshotMessages(messages: readonly AiChatMessage[]): AiChatMessage[] {
  return messages.map(message => Object.freeze({
    role: message.role,
    content: message.content,
  }) as AiChatMessage)
}

function isVisibleFocusable(element: HTMLElement | null): element is HTMLElement {
  if (!element || !element.isConnected || element === document.body || element === document.documentElement) return false
  if (element.hasAttribute('disabled') || element.getAttribute('aria-hidden') === 'true') return false
  const styles = window.getComputedStyle(element)
  return styles.display !== 'none' && styles.visibility !== 'hidden'
}

function openChat(): void {
  syncActorContext()
  const activeElement = document.activeElement instanceof HTMLElement ? document.activeElement : null
  opener = isVisibleFocusable(activeElement) ? activeElement : null
  isOpen.value = true
  void nextTick(() => {
    if (chatInputRef.value && !chatInputRef.value.disabled) {
      chatInputRef.value.focus()
      return
    }
    closeButtonRef.value?.focus()
  })
}

function openFromAccount(): void { openChat() }

function openFromLauncher(): void { openChat() }

function scrollToBottom(): void {
  nextTick(() => {
    if (msgListRef.value) {
      msgListRef.value.scrollTop = msgListRef.value.scrollHeight
    }
  })
}

// 监听窗口打开，自动滚动到底部
watch(isOpen, (val) => {
  if (val) scrollToBottom()
})

function stop(): void {
  const request = activeRequest
  const handle = request?.handle || streamHandle.value
  if (request) invalidateRequest(request)
  else streamHandle.value = null
  isTyping.value = false
  // The request is invalidated before cancel so synchronous transport
  // callbacks cannot alter state belonging to a later request/session.
  handle?.cancel()
}

function close(): void {
  stop()
  const previousOpener = opener
  isOpen.value = false
  opener = null
  void nextTick(() => {
    if (isVisibleFocusable(previousOpener)) {
      previousOpener.focus()
      return
    }
    // The floating launcher is replaced while the dialog is open. Restore
    // focus to its new visible DOM node when it is the originating control.
    const launcher = document.querySelector<HTMLElement>('[data-testid="chat-launcher"]')
    if (isVisibleFocusable(launcher)) launcher.focus()
  })
}

function requestLogin(): void {
  window.dispatchEvent(new CustomEvent('open-login-modal', { detail: { source: 'ai-chat' } }))
}

function send(): void {
  const content = inputMsg.value.trim()
  syncActorContext()
  if (disposed || !content || isTyping.value) return
  if (isGuest.value) {
    requestLogin()
    return
  }

  // 添加用户消息
  history.value.push({ role: 'user', content })
  inputMsg.value = ''
  isTyping.value = true
  scrollToBottom()

  const request: ChatRequest = {
    epoch: actorEpoch,
    context: { ...actorContext },
    messages: snapshotMessages(history.value.slice(-10)),
    handle: null,
    active: true,
    replyIndex: -1,
    currentReply: '',
  }
  activeRequest = request

  const onMessage = (data: unknown): void => {
    if (!isCurrentRequest(request)) return
    const payload = (data ?? {}) as Partial<AiChatMessage>
    // 收到第一个 chunk 时，初始化 assistant 消息
    if (request.replyIndex === -1) {
      history.value.push({ role: 'assistant', content: '' })
      request.replyIndex = history.value.length - 1
      // Keep the stream controls visible until the provider closes or is cancelled.
    }
    request.currentReply += (payload.content || '')
    const reply = history.value[request.replyIndex]
    if (!reply) return
    reply.content = request.currentReply
    scrollToBottom()
  }

  const onError = (): void => {
    if (!isCurrentRequest(request)) return
    if (request.replyIndex === -1 || !history.value[request.replyIndex]?.content) {
      history.value.push({ role: 'assistant', content: '暂时无法连接 AI 服务，请稍后再试。' })
      scrollToBottom()
    }
    isTyping.value = false
    invalidateRequest(request)
  }

  const onComplete = (): void => {
    if (!isCurrentRequest(request)) return
    isTyping.value = false
    invalidateRequest(request)
  }

  let handle: ChatStreamHandle | null = null
  try {
    handle = createChatStream(request.messages, onMessage, onError, onComplete)
  } catch (_) {
    if (isCurrentRequest(request)) {
      if (request.replyIndex === -1 || !history.value[request.replyIndex]?.content) {
        history.value.push({ role: 'assistant', content: '暂时无法连接 AI 服务，请稍后再试。' })
        scrollToBottom()
      }
      isTyping.value = false
      invalidateRequest(request)
    }
    return
  }

  request.handle = handle
  if (!request.active || activeRequest !== request || !isCurrentRequest(request)) {
    handle.cancel()
    return
  }
  streamHandle.value = handle
  void handle.done.then(
    () => {
      if (isCurrentRequest(request)) {
        isTyping.value = false
        invalidateRequest(request)
      }
    },
    () => {
      if (isCurrentRequest(request)) {
        isTyping.value = false
        invalidateRequest(request)
      }
    },
  )
}

function onAuthStateChanged(): void {
  syncActorContext(true)
}

watch(
  () => [authStore.token, readOwnerKey(authStore.user)],
  () => syncActorContext(),
  { flush: 'sync' },
)

onMounted(() => {
  window.addEventListener('open-ai-chat', openFromAccount)
  window.addEventListener('auth-state-changed', onAuthStateChanged)
})
onBeforeUnmount(() => {
  disposed = true
  window.removeEventListener('open-ai-chat', openFromAccount)
  window.removeEventListener('auth-state-changed', onAuthStateChanged)
  stop()
})
</script>
