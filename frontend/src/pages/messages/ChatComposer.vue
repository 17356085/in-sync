<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, useId } from 'vue'
import UiIcon from '@/components/UiIcon.vue'

const draft = defineModel<string>({ required: true })
const props = defineProps<{ busy: boolean; limitReached: boolean }>()
const emit = defineEmits<{ send: [] }>()

const maxLength = 1000
const emojis = [
  ['😀', '开心'], ['😂', '笑哭'], ['🥹', '感动'], ['🥰', '喜欢'], ['😅', '尴尬'], ['😆', '大笑'],
  ['😉', '眨眼'], ['🤔', '思考'], ['😮', '惊讶'], ['😭', '大哭'], ['😴', '困了'], ['🙃', '倒脸'],
  ['👋', '挥手'], ['👍', '点赞'], ['👏', '鼓掌'], ['🙌', '欢呼'], ['🙏', '感谢'], ['🤝', '握手'],
  ['❤️', '爱心'], ['✨', '闪光'], ['🎉', '庆祝'], ['💡', '灵感'], ['☕', '咖啡'], ['🌿', '绿叶'],
]
const input = ref<HTMLTextAreaElement | null>(null)
const form = ref<HTMLFormElement | null>(null)
const trigger = ref<HTMLButtonElement | null>(null)
const picker = ref<HTMLElement | null>(null)
const showPicker = ref(false)
const pickerId = useId()

async function togglePicker() {
  showPicker.value = !showPicker.value
  if (showPicker.value) {
    await nextTick()
    picker.value?.querySelector('button')?.focus()
  }
}

function dismissPicker(event: KeyboardEvent) {
  if (!showPicker.value) return
  event.preventDefault()
  showPicker.value = false
  trigger.value?.focus()
}

function closeOutside(target: EventTarget | null) {
  if (target instanceof Node && !form.value?.contains(target)) {
    showPicker.value = false
  }
}

function onPointerDown(event: PointerEvent) {
  closeOutside(event.target)
}

onMounted(() => document.addEventListener('pointerdown', onPointerDown))
onBeforeUnmount(() => document.removeEventListener('pointerdown', onPointerDown))

async function insertEmoji(emoji: string) {
  const element = input.value
  if (!element || props.busy) return
  const { selectionStart, selectionEnd } = element
  const value = draft.value.slice(0, selectionStart) + emoji + draft.value.slice(selectionEnd)
  if (value.length > maxLength) return
  draft.value = value
  showPicker.value = false
  await nextTick()
  element.focus()
  element.setSelectionRange(selectionStart + emoji.length, selectionStart + emoji.length)
}

function submit() {
  if (props.busy || props.limitReached || !draft.value.trim()) return
  showPicker.value = false
  emit('send')
}
</script>

<template>
  <form ref="form" class="chat-compose" @submit.prevent="submit" @keydown.esc="dismissPicker" @focusout="closeOutside($event.relatedTarget)">
    <textarea
      ref="input"
      v-model="draft"
      class="ui-field chat-compose__input"
      :maxlength="maxLength"
      aria-label="消息内容"
      placeholder="输入消息"
      :disabled="busy"
    />
    <div class="chat-compose__toolbar">
      <button
        ref="trigger"
        type="button"
        class="ui-icon-button"
        aria-label="表情"
        title="表情"
        :aria-controls="pickerId"
        :aria-expanded="showPicker"
        :disabled="busy"
        @mousedown.prevent
        @click="togglePicker"
      ><UiIcon name="smile" /></button>
      <div v-show="showPicker" :id="pickerId" ref="picker" class="ui-panel chat-compose__picker" role="group" aria-label="选择表情">
        <button v-for="[emoji, label] in emojis" :key="emoji" type="button" :title="label" :aria-label="label" @click="insertEmoji(emoji)">
          {{ emoji }}
        </button>
      </div>
      <button type="submit" class="ui-button-primary" :disabled="busy || !draft.trim() || limitReached" @mousedown.prevent>
        <UiIcon name="send" />{{ busy ? '发送中' : '发送' }}
      </button>
    </div>
  </form>
</template>

<style scoped>
.chat-compose { position: relative; display: grid; gap: .35rem; min-width: 0; }
.chat-compose__input {
  display: block;
  min-width: 0;
  width: 100%;
  height: 4.5rem;
  resize: none;
  overflow: auto;
  line-height: 1.5;
}
.chat-compose__toolbar { display: flex; align-items: center; justify-content: space-between; gap: .5rem; }
.chat-compose__toolbar [aria-expanded="true"] { background: var(--ui-accent-soft); color: var(--ui-accent); }
.chat-compose__toolbar .ui-button-primary:disabled {
  border-color: var(--ui-border);
  background: var(--ui-subtle);
  color: var(--ui-muted);
}
.chat-compose__picker {
  position: absolute;
  z-index: 2;
  inset-inline-start: 0;
  inset-block-end: calc(100% + .5rem);
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: .15rem;
  width: min(100%, 18rem);
  max-height: min(12rem, max(6rem, calc(var(--mobile-viewport-height, 100dvh) - 13rem)));
  overflow: auto;
  padding: .35rem;
  box-shadow: 0 2px 8px rgb(0 0 0 / .12);
}
.chat-compose__picker button { min-height: 40px; font-size: 1.35rem; border-radius: 6px; }
.chat-compose__picker button:is(:hover, :focus-visible) { background: var(--ui-subtle); }
@media (max-width: 767px) {
  .chat-compose__input { font-size: 1rem; }
}
@media (max-width: 360px) {
  .chat-compose__picker { grid-template-columns: repeat(5, minmax(0, 1fr)); }
}
</style>
