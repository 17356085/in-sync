<template>
  <button
    class="ui-icon-button shrink-0 text-[var(--ui-ink)]"
    aria-label="登录"
    title="登录"
    @click="$emit('open-login')"
  >
    <UiIcon name="userPlus" />
    <span class="sr-only">登录</span>
  </button>
</template>

<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'

defineEmits<{
  'open-login': []
}>()
</script>
