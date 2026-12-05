<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import type { DisconnectAccountProof } from '@/api/connected'
import { isValidEmail, isValidPhone } from '@/utils/validators'

const props = defineProps<{ pending: boolean; error: string }>()
const emit = defineEmits<{
  submit: [proof: Omit<DisconnectAccountProof, 'bindingTag'>]
  cancel: []
  refresh: []
  edit: []
}>()

const identifier = ref('')
const password = ref('')
const validationError = ref('')
const shownError = computed(() => validationError.value || props.error)

function onInput(): void {
  validationError.value = ''
  emit('edit')
}

function submit(): void {
  if (props.pending) return
  const raw = identifier.value.trim()
  const normalized = raw.includes('@') ? raw.toLowerCase() : raw
  if (!isValidEmail(normalized) && !isValidPhone(normalized)) {
    validationError.value = '请输入用于密码登录的邮箱或手机号。'
    return
  }
  if (!password.value) {
    validationError.value = '请输入用于登录的当前密码。'
    return
  }
  const currentPassword = password.value
  password.value = ''
  validationError.value = ''
  emit('submit', { identifier: normalized, currentPassword })
}

onBeforeUnmount(() => {
  identifier.value = ''
  password.value = ''
})
</script>

<template>
  <form id="connected-disconnect-form" class="connected-unlink-form" :aria-busy="pending" @submit.prevent="submit">
    <p class="connected-unlink-warning">解绑后，使用该第三方账号登录将不再进入当前账号，可能创建新账号。</p>
    <div class="connected-unlink-field">
      <label for="connected-disconnect-identifier">本地登录邮箱或手机号</label>
      <input id="connected-disconnect-identifier" v-model.trim="identifier" class="ui-field w-full"
             autocomplete="username" maxlength="255" :disabled="pending"
             :aria-describedby="shownError ? 'connected-disconnect-error' : undefined" @input="onInput" />
    </div>
    <div class="connected-unlink-field">
      <label for="connected-disconnect-password">当前本地登录密码</label>
      <input id="connected-disconnect-password" v-model="password" class="ui-field w-full" type="password"
             autocomplete="current-password" maxlength="1024" :disabled="pending"
             :aria-describedby="shownError ? 'connected-disconnect-error' : undefined" @input="onInput" />
    </div>
    <p v-if="shownError" id="connected-disconnect-error" class="ui-error text-sm" role="alert" aria-live="assertive">{{ shownError }}</p>
    <div class="connected-unlink-actions">
      <button type="submit" class="ui-button-primary disabled:opacity-60" :disabled="pending">
        {{ pending ? '正在验证…' : '确认解绑' }}
      </button>
      <button type="button" class="ui-button" :disabled="pending" @click="emit('cancel')">取消</button>
      <button v-if="error" type="button" class="ui-button" :disabled="pending" @click="emit('refresh')">刷新关联状态</button>
    </div>
  </form>
</template>

<style scoped>
.connected-unlink-form { display: grid; gap: 12px; max-width: 560px; margin-top: 16px; padding: 14px; border: 1px solid var(--ui-border); border-radius: 8px; background: color-mix(in srgb, var(--ui-subtle) 46%, var(--ui-surface)); }
.connected-unlink-warning { color: var(--ui-muted); font-size: .8125rem; line-height: 1.55; }
.connected-unlink-field { display: grid; gap: 6px; }
.connected-unlink-field label { color: var(--ui-ink); font-size: .8125rem; font-weight: 650; }
.connected-unlink-actions { display: flex; flex-wrap: wrap; gap: 8px; padding-top: 2px; }
@media (max-width: 460px) {
  .connected-unlink-actions > .ui-button, .connected-unlink-actions > .ui-button-primary { flex: 1 1 auto; }
}
</style>
