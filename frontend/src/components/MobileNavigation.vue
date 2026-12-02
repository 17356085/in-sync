<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'

const navigationItems = [
  { name: 'discover', path: '/discover', label: '发现', icon: 'discover' },
  { name: 'sections', path: '/sections', label: '分区', icon: 'section' },
  { name: 'feed', path: '/feed', label: '动态', icon: 'activity' },
  { name: 'ranking', path: '/ranking', label: '排行', icon: 'rank' },
  { name: 'me', path: '/me', label: '我的', icon: 'profile' },
] as const
</script>

<template>
  <nav class="mobile-navigation" aria-label="移动端导航">
    <ul class="mobile-navigation__list">
      <li v-for="item in navigationItems" :key="item.name" class="mobile-navigation__item">
        <RouterLink :to="item.path" custom v-slot="{ href, navigate, isActive }">
          <a
            :href="href"
            class="mobile-navigation__link"
            :class="{ 'mobile-navigation__link--active': isActive }"
            :aria-current="isActive ? 'page' : undefined"
            @click="navigate"
          >
            <UiIcon :name="item.icon" />
            <span>{{ item.label }}</span>
          </a>
        </RouterLink>
      </li>
    </ul>
  </nav>
</template>

<style scoped>
.mobile-navigation {
  position: fixed;
  inset-inline: 0;
  bottom: 0;
  z-index: var(--ui-z-navigation, 40);
  display: block;
  padding-bottom: env(safe-area-inset-bottom, 0px);
  border-top: 1px solid var(--ui-border);
  background: color-mix(in srgb, var(--ui-surface) 96%, transparent);
  color: var(--ui-muted);
  box-shadow: 0 -4px 18px rgb(15 23 42 / 0.08);
  backdrop-filter: blur(14px);
}

.mobile-navigation__list {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  height: 64px;
  min-height: 64px;
  box-sizing: border-box;
  margin: 0;
  padding: 4px 8px;
  list-style: none;
}

.mobile-navigation__item {
  min-width: 0;
}

.mobile-navigation__link {
  display: flex;
  min-width: 48px;
  min-height: 48px;
  height: 100%;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  border-radius: 12px;
  color: inherit;
  font-size: 0.72rem;
  font-weight: 600;
  line-height: 1.1;
  text-decoration: none;
  transition: background-color 160ms ease-out, color 160ms ease-out;
}

.mobile-navigation__link svg {
  width: 21px;
  height: 21px;
  flex: 0 0 auto;
}

.mobile-navigation__link:hover,
.mobile-navigation__link:focus-visible,
.mobile-navigation__link--active {
  color: var(--ui-accent);
  background: var(--ui-accent-soft);
}

@media (min-width: 1024px) {
  .mobile-navigation {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .mobile-navigation__link {
    transition: none;
  }
}
</style>
