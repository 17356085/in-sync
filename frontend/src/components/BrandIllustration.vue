<script setup lang="ts">
defineProps<{
  name: 'dialog' | 'search-empty' | 'bookmarks-empty' | 'not-found'
}>()
</script>

<template>
  <span class="brand-illustration" :data-illustration="name" aria-hidden="true"></span>
</template>

<style scoped>
.brand-illustration {
  display: block;
  background: center / contain no-repeat;
  opacity: .64;
  pointer-events: none;
}

[data-illustration="dialog"] {
  aspect-ratio: 360 / 188;
  background-image: url('@/assets/brand/conversation-light.webp');
}

[data-illustration="search-empty"],
[data-illustration="bookmarks-empty"],
[data-illustration="not-found"] {
  opacity: .9;
}

[data-illustration="search-empty"] {
  aspect-ratio: 195 / 390;
  background-image: url('@/assets/images/mascots/mascot-sound-search-empty-cutout.webp');
}

[data-illustration="bookmarks-empty"] {
  aspect-ratio: 129 / 390;
  background-image: url('@/assets/images/mascots/mascot-echo-empty-bookmarks-cutout.webp');
}

[data-illustration="not-found"] {
  aspect-ratio: 628 / 654;
  background-image: url('@/assets/images/mascots/mascot-duo-404-map-cutout.webp');
}

.dark .brand-illustration { opacity: .50; }
.dark [data-illustration="dialog"] { background-image: url('@/assets/brand/conversation-dark.webp'); }
.dark [data-illustration="search-empty"],
.dark [data-illustration="bookmarks-empty"],
.dark [data-illustration="not-found"] { opacity: .77; }

@media (forced-colors: active) {
  .brand-illustration { display: none; }
}
</style>
