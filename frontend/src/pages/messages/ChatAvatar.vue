<script setup lang="ts">
import { computed, ref } from 'vue'
import UiIcon from '@/components/UiIcon.vue'
import { normalizeImageUrl } from '@/utils/image'

const props = defineProps<{ name?: string; url?: string | null; group?: boolean }>()
const source = computed(() => normalizeImageUrl(props.url))
const failed = ref('')
const initial = computed(() => Array.from(props.name?.trim() || 'U')[0]?.toUpperCase())

function onError(event: Event) {
  failed.value = (event.currentTarget as HTMLImageElement).getAttribute('src') || ''
}
</script>

<template>
  <span class="chat-avatar" aria-hidden="true">
    <img v-if="source && source !== failed" :key="source" :src="source" alt="" loading="lazy" @error="onError" />
    <UiIcon v-else-if="group" name="users" />
    <template v-else>{{ initial }}</template>
  </span>
</template>

<style scoped>
.chat-avatar { overflow: hidden; }
.chat-avatar img { width: 100%; height: 100%; object-fit: cover; }
</style>
