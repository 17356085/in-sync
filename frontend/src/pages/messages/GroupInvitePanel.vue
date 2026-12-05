<script setup lang="ts">
import ChatFriendPicker from './ChatFriendPicker.vue'
import UiIcon from '@/components/UiIcon.vue'

defineProps<{
  busy: boolean
  loading: boolean
  ready: boolean
  error: string
  status: string
  exclude: number[]
}>()

const selected = defineModel<number[]>({ required: true })
const emit = defineEmits<{
  (event: 'close'): void
  (event: 'retry'): void
  (event: 'send'): void
}>()
</script>

<template>
  <section id="group-invite-panel" class="messages__invite-panel messages__content" aria-labelledby="group-invite-title">
    <div class="messages__invite-heading">
      <h3 id="group-invite-title" class="font-semibold">邀请好友</h3>
      <button type="button" class="ui-icon-button" aria-label="关闭邀请面板" title="关闭邀请面板" :disabled="busy" @click="emit('close')">
        <UiIcon name="close" />
      </button>
    </div>
    <p v-if="loading" class="ui-muted text-sm" role="status">加载中…</p>
    <ChatFriendPicker v-else-if="ready" v-model="selected" :exclude="exclude" :limit="1" />
    <div v-else class="flex flex-wrap items-center gap-2" role="alert">
      <p class="ui-error">{{ error || '无法读取群成员' }}</p>
      <button type="button" class="ui-button" :disabled="busy || loading" @click="emit('retry')"><UiIcon name="refresh" />重试</button>
    </div>
    <p v-if="status" class="ui-success" role="status">{{ status }}</p>
    <p v-if="error && ready" class="ui-error" role="alert">{{ error }}</p>
    <button type="button" class="ui-button-primary justify-self-end" :disabled="busy || loading || !ready || !selected.length" @click="emit('send')">
      {{ busy ? '发送中…' : '发送邀请' }}
    </button>
  </section>
</template>

<style scoped>
.messages__invite-panel { flex: none; max-height: min(28rem, 55%); overflow: auto; }
.messages__invite-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: .75rem; }
.messages__invite-panel .ui-success { color: var(--ui-success); font-size: .875rem; }
</style>
