<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import ThreadListThumbnail from './ThreadListThumbnail.vue'
import UiIcon from './UiIcon.vue'

defineProps<{ to: RouteLocationRaw; title: string; excerpt?: string; imageUrl?: string }>()
</script>

<template>
  <li class="thread-list-row ui-list-row">
    <div class="thread-list-row__layout">
      <div class="thread-list-row__body">
        <h2 class="text-lg font-semibold leading-snug">
          <router-link :to="to" class="thread-list-row__link">
            <span class="line-clamp-2"><slot name="title">{{ title }}</slot></span>
            <UiIcon name="chevronRight" class="thread-list-row__open" />
          </router-link>
        </h2>
        <p v-if="excerpt" class="thread-list-row__excerpt mt-1 line-clamp-2">{{ excerpt }}</p>
        <div v-if="$slots.tags" class="thread-list-row__tags mt-2 flex flex-wrap gap-2"><slot name="tags" /></div>
        <div v-if="$slots.meta" class="thread-list-row__meta"><slot name="meta" /></div>
      </div>
      <ThreadListThumbnail :src="imageUrl" />
    </div>
    <div v-if="$slots.actions" class="thread-list-row__actions"><slot name="actions" /></div>
  </li>
</template>

<style scoped>
.thread-list-row { position: relative; isolation: isolate; padding: 14px 3rem 14px 20px; }
.thread-list-row__layout { display: flex; min-width: 0; align-items: flex-start; gap: 12px; }
.thread-list-row__body { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.thread-list-row__body h2, .thread-list-row__excerpt { max-width: var(--thread-list-copy-width, 72ch); }
.thread-list-row__link { display: block; color: var(--ui-ink); }
.thread-list-row__link::after { content: ''; position: absolute; inset: 0; }
.thread-list-row__link:focus-visible { outline: none; }
.thread-list-row__link:focus-visible::after { outline: 2px solid var(--ui-accent); outline-offset: -3px; }
.thread-list-row__link:is(:hover, :focus-visible), .thread-list-row__link:is(:hover, :focus-visible) .thread-list-row__open { color: var(--ui-accent); }
.thread-list-row__open {
  position: absolute;
  inset-inline-end: 1rem;
  inset-block-start: 50%;
  translate: 0 -50%;
  inline-size: 1rem;
  block-size: 1rem;
  color: var(--ui-muted);
}
.thread-list-row__excerpt { color: var(--ui-muted); font-size: .875rem; line-height: 1.65; }
.thread-list-row__meta {
  display: flex;
  min-width: 0;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  margin-top: 8px;
  color: var(--ui-muted);
  font-size: .75rem;
  line-height: 1.5;
}
.thread-list-row__actions {
  display: flex;
  min-width: 0;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--ui-border);
}
.thread-list-row__actions :deep(:is(a, button)),
.thread-list-row__tags :deep(a),
.thread-list-row__meta :deep(:is(a, time)) { position: relative; z-index: 1; }

@media (min-width: 1024px) {
  .thread-list-row__layout { gap: 20px; }
}
@media (max-width: 639px) {
  .thread-list-row { padding-inline: 14px 2rem; }
  .thread-list-row__open { inset-inline-end: .6rem; }
  .thread-list-row h2 { font-size: 17px; line-height: 1.5; }
}
</style>
