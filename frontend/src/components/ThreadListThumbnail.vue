<script setup lang="ts">
import { ref, watch } from 'vue'

const props = defineProps<{ src?: string }>()
const failed = ref(false)
watch(() => props.src, () => { failed.value = false })
</script>

<template>
  <div v-if="src && !failed" class="thread-list-thumbnail" aria-hidden="true">
    <img :key="src" :src="src" alt="" loading="lazy" @error="failed = true" />
  </div>
</template>

<style scoped>
.thread-list-thumbnail {
  flex: none;
  width: 72px;
  aspect-ratio: 1.25;
  overflow: hidden;
  border-radius: 7px;
  border: 1px solid var(--ui-border);
}

.thread-list-thumbnail img { display: block; width: 100%; height: 100%; object-fit: cover; }

@media (min-width: 1024px) {
  .thread-list-thumbnail { width: clamp(88px, 9vw, 144px); }
}
</style>
