<script setup lang="ts">
defineProps<{ name: 'dialog' | 'book' }>()
</script>

<template>
  <span class="brand-illustration" :data-illustration="name" aria-hidden="true"></span>
</template>

<style scoped>
.brand-illustration {
  display: block;
  width: 100%;
  background: center / contain no-repeat;
  opacity: .64;
  pointer-events: none;
}

[data-illustration="book"] {
  aspect-ratio: 480 / 220;
  border-radius: var(--ui-radius);
  background-image: url('@/assets/brand/reading-light.webp');
}

[data-illustration="dialog"] {
  aspect-ratio: 360 / 188;
  background-image: url('@/assets/brand/conversation-light.webp');
}

.dark .brand-illustration { opacity: .50; }
.dark [data-illustration="book"] { background-image: url('@/assets/brand/reading-dark.webp'); }
.dark [data-illustration="dialog"] { background-image: url('@/assets/brand/conversation-dark.webp'); }

@media (forced-colors: active) {
  .brand-illustration { display: none; }
}
</style>
