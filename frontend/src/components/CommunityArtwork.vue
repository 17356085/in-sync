<script setup lang="ts">
defineProps<{ scene: 'community' | 'personal' | 'reading' }>()
</script>

<template>
  <div class="community-artwork" :data-scene="scene" aria-hidden="true">
    <span class="community-artwork__window"></span>
    <span v-if="scene !== 'personal'" class="community-artwork__notebook"></span>
  </div>
</template>

<style scoped>
.community-artwork { display: none; }

@media (min-width: 1280px) and (forced-colors: none) {
  .community-artwork {
    display: block;
    position: fixed;
    inset: 0;
    pointer-events: none;
    --artwork-gutter: max(0px, (100vw - var(--ui-shell-width)) / 2);
    --artwork-end-gutter: var(--artwork-gutter);
  }

  .community-artwork[data-scene='reading'] {
    --artwork-end-gutter: max(var(--ui-reading-end-inset), 100vw - var(--artwork-gutter) - var(--ui-reading-shell-width));
  }

  .community-artwork__window {
    position: absolute;
    bottom: 0;
    left: 0;
    width: min(235px, var(--artwork-gutter));
    aspect-ratio: .47;
    max-height: 65vh;
    background: url('@/assets/brand/window-paper-plane.webp') left bottom / auto 100% no-repeat;
    mask-image: linear-gradient(to right, #000 52%, transparent);
    opacity: .53;
  }

  .community-artwork__notebook {
    position: absolute;
    right: 0;
    bottom: clamp(62px, 11dvh, 112px);
    width: min(285px, var(--artwork-end-gutter));
    aspect-ratio: 1;
    background: url('@/assets/brand/notebook-gingko.webp') right bottom / contain no-repeat;
    opacity: .4;
  }

  .community-artwork[data-scene='reading'] .community-artwork__notebook { opacity: .32; }
  .dark .community-artwork .community-artwork__window,
  .dark .community-artwork .community-artwork__notebook { opacity: .22; }
}
</style>
