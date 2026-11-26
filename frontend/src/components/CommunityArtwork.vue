<template>
  <div class="community-artwork" aria-hidden="true">
    <span class="community-artwork-left"></span>
    <span class="community-artwork-right"></span>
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
    opacity: .32;
  }

  .community-artwork span {
    position: absolute;
    bottom: 0;
    width: min(310px, calc((100vw - var(--ui-shell-width)) / 2));
    aspect-ratio: 320 / 570;
    background: bottom / contain no-repeat;
  }

  .community-artwork .community-artwork-left {
    left: 0;
    mask-image: linear-gradient(to right, #000 30%, transparent);
    background-image: url('@/assets/brand/shore-left-light.webp');
  }

  .community-artwork .community-artwork-right {
    right: 0;
    width: min(210px, calc((100vw - var(--ui-shell-width)) / 2));
    mask-image: linear-gradient(to left, #000 24%, transparent);
    background-image: url('@/assets/brand/shore-right-light.webp');
  }

  .dark .community-artwork { opacity: .24; }
  .dark .community-artwork-left { background-image: url('@/assets/brand/shore-left-dark.webp'); }
  .dark .community-artwork-right { background-image: url('@/assets/brand/shore-right-dark.webp'); }
}
</style>
