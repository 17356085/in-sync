<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { friends } from '@/api/chat'
import ChatAvatar from './ChatAvatar.vue'
import UiIcon from '@/components/UiIcon.vue'
import type { User } from '@/types'

const props = defineProps<{ exclude?: number[]; limit: number }>()
const selected = defineModel<number[]>({ required: true })
const search = ref('')
const total = ref(0)
const users = ref<User[]>([])
const loading = ref(false)
const failed = ref(false)
let requestId = 0

const excluded = computed(() => new Set((props.exclude ?? []).map(Number)))
const keyword = computed(() => search.value.trim().toLocaleLowerCase())
const visibleUsers = computed(() => users.value.filter(user => {
  if (excluded.value.has(Number(user.id))) return false
  if (!keyword.value) return true
  const values = [user.nickname, user.username].filter(Boolean).map(value => String(value).toLocaleLowerCase())
  return values.some(value => value.includes(keyword.value))
}))

async function loadFriends() {
  const currentRequest = ++requestId
  loading.value = true
  failed.value = false
  try {
    const pageSize = 50
    const first = await friends(1, pageSize)
    if (currentRequest !== requestId) return
    const pageCount = Math.max(1, Math.ceil(first.total / pageSize))
    const items = [...first.items]
    users.value = items
    total.value = first.total
    for (let page = 2; page <= pageCount; page += 1) {
      const result = await friends(page, pageSize)
      if (currentRequest !== requestId) return
      items.push(...result.items)
      const deduplicated = new Map(items.map(user => [Number(user.id), user]))
      users.value = [...deduplicated.values()]
    }
    const deduplicated = new Map(items.map(user => [Number(user.id), user]))
    users.value = [...deduplicated.values()]
    total.value = first.total
  } catch {
    if (currentRequest === requestId) failed.value = true
  } finally {
    if (currentRequest === requestId) loading.value = false
  }
}

watch(() => props.exclude?.join(','), () => {
  const blocked = excluded.value
  selected.value = selected.value.filter(id => !blocked.has(Number(id)))
}, { immediate: true })

void loadFriends()
onUnmounted(() => { requestId += 1 })

function toggle(id: number) {
  if (selected.value.includes(id)) selected.value = selected.value.filter(value => value !== id)
  else if (props.limit === 1) selected.value = [id]
  else if (selected.value.length < props.limit) selected.value = [...selected.value, id]
}
</script>

<template>
  <fieldset class="messages__friend-picker space-y-2">
    <legend :class="limit === 1 ? 'sr-only' : 'text-sm font-medium'">选择好友</legend>
    <label class="sr-only" for="chat-friend-search">搜索好友</label>
    <div v-if="total" class="relative">
      <input id="chat-friend-search" v-model="search" class="ui-field w-full" type="search"
        autocomplete="off" placeholder="搜索好友" />
    </div>
    <p v-if="loading" role="status" class="ui-muted text-sm">加载中…</p>
    <div v-else-if="failed" class="flex flex-wrap items-center gap-2" role="alert">
      <p class="ui-error">好友加载失败</p>
      <button type="button" class="ui-button" @click="loadFriends"><UiIcon name="refresh" />重试</button>
    </div>
    <p v-if="!loading && !failed && !total" class="ui-muted text-sm">暂无好友</p>
    <p v-if="!loading && !failed && total && !visibleUsers.length" class="ui-muted text-sm">
      {{ keyword ? '未找到好友' : '暂无可邀请的好友' }}
    </p>
    <div v-if="visibleUsers.length" class="messages__friend-picker-list">
      <button v-for="user in visibleUsers" :key="user.id" type="button" class="messages__friend-picker-option"
        :aria-pressed="selected.includes(Number(user.id))"
        :disabled="limit > 1 && !selected.includes(Number(user.id)) && selected.length >= limit"
        @click="toggle(Number(user.id))">
        <ChatAvatar class="messages__friend-picker-avatar" :name="user.nickname || user.username" :url="user.avatarUrl" />
        <span class="min-w-0 flex-1 truncate text-start">{{ user.nickname || user.username }}</span>
        <UiIcon v-if="selected.includes(Number(user.id))" class="h-4 w-4 shrink-0" name="check" />
      </button>
    </div>
    <p v-if="limit > 1 && selected.length" class="ui-muted text-sm">已选 {{ selected.length }} 人</p>
  </fieldset>
</template>

<style scoped>
.messages__friend-picker-list { display: grid; gap: .35rem; max-height: 15rem; overflow: auto; padding: .15rem; }
.messages__friend-picker-option { display: flex; min-width: 0; align-items: center; gap: .6rem; padding: .45rem .55rem; border-radius: .5rem; text-align: start; }
.messages__friend-picker-option:hover:not(:disabled), .messages__friend-picker-option[aria-pressed="true"] { background: var(--ui-accent-soft); color: var(--ui-accent); }
.messages__friend-picker-option:disabled { cursor: not-allowed; opacity: .5; }
.messages__friend-picker-avatar { width: 2rem; height: 2rem; flex: 0 0 auto; border-radius: 50%; background: var(--ui-accent-soft); color: var(--ui-accent); display: inline-flex; align-items: center; justify-content: center; font-size: .72rem; font-weight: 700; }
</style>
