<template>
  <div class="flex items-center gap-1 sm:gap-2">
    <router-link :to="profileLink" class="flex min-w-0 items-center gap-2 hover:opacity-90">
      <img
        :src="resolvedAvatarUrl"
        alt="avatar"
        class="h-8 w-8 rounded-full border border-[var(--ui-border)] bg-[var(--ui-subtle)] object-cover"
      />
      <span class="max-w-28 truncate text-[var(--ui-ink)]">{{ displayLabel }}</span>
    </router-link>
    <button class="ui-icon-button shrink-0" aria-label="登出" title="登出" @click="$emit('logout')">
      <UiIcon name="logout" />
      <span class="sr-only">登出</span>
    </button>
  </div>
</template>

<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'
import { computed } from 'vue'
import { normalizeImageUrl } from '@/utils/image'
import type { User } from '@/types'

const props = defineProps<{
  user: User | null
  avatarUrl: string
  displayName: string
}>()

defineEmits<{
  logout: []
}>()

const currentUserId = computed(() => props.user?.id || props.user?.userId || null)
const profileLink = computed(() => (
  currentUserId.value
    ? { name: 'user-profile', params: { id: currentUserId.value } }
    : { name: 'users' }
))
const displayLabel = computed(() => props.displayName || props.user?.username || '')
const resolvedAvatarUrl = computed(() => {
  if (props.avatarUrl) {
    return normalizeImageUrl(props.avatarUrl)
  }
  return `https://api.dicebear.com/7.x/initials/svg?seed=${displayLabel.value || 'U'}`
})
</script>
