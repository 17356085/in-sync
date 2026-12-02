<script setup lang="ts">
import BrandIllustration from '@/components/BrandIllustration.vue'
import UiIcon from '@/components/UiIcon.vue'
</script>

<template>
  <section class="ui-page not-found-page" aria-labelledby="not-found-title">
    <div class="not-found-copy">
      <h1 id="not-found-title" class="ui-title">页面找不到了</h1>
      <router-link :to="{ name: 'discover' }" class="ui-button-primary">
        <UiIcon name="back" />
        返回发现
      </router-link>
    </div>
    <BrandIllustration name="not-found" class="not-found-art" />
  </section>
</template>

<style scoped>
.not-found-page {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: clamp(1.5rem, 6vw, 5rem);
  width: min(100%, 46rem);
  min-height: clamp(22rem, 60vh, 36rem);
  margin: 0 auto;
  padding: clamp(1rem, 4vw, 2rem);
}

.not-found-copy h1 { margin-bottom: 1rem; }
.not-found-art { width: min(48%, 20rem); }

@media (max-width: 640px) {
  .not-found-page { flex-direction: column; text-align: center; }
  .not-found-art { width: min(56%, 12rem); }
}
</style>
