<template>
  <div class="flex min-w-0 items-center gap-1 sm:gap-2 lg:gap-3">
    <router-link to="/discover" class="brand-home inline-flex min-h-12 shrink-0 items-center gap-2 lg:min-h-0" aria-label="返回发现">
      <IconSite />
      <span class="min-w-0 max-w-[4rem] truncate text-base font-bold tracking-tight text-[var(--ui-ink)] lg:max-w-none lg:text-lg">{{ SITE_NAME }}</span>
    </router-link>
  </div>
</template>

<script setup lang="ts">
import { SITE_NAME } from '@/config/brand'
import IconSite from '@/components/icons/IconSite.vue'
</script>

<style scoped>
@media (prefers-reduced-motion: no-preference) {
  .brand-home:is(:hover, :focus-visible) :deep(.site-logo-stem) {
    transform-box: fill-box;
    transform-origin: center;
    animation: brand-wave 420ms ease-out;
  }
  @keyframes brand-wave {
    0%, 100% { transform: scaleY(1); }
    35% { transform: scaleY(1.25); }
  }
}
</style>
