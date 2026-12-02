<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { listSections } from '@/api/sections'
import { homeOverviewEnabled } from '@/api/homeOverview'
import { useAuthStore } from '@/stores/auth'
import PopularTagsPanel from '@/components/sidebar/PopularTagsPanel.vue'
import FollowingFeedPanel from '@/components/sidebar/FollowingFeedPanel.vue'
import RecentVisitsPanel from '@/components/sidebar/RecentVisitsPanel.vue'
import UiIcon from '@/components/UiIcon.vue'
import { sectionArtwork } from '@/config/sectionArtwork'
import type { Id, Section } from '@/types'

const props = defineProps<{ sectionId: Id | null; currentSectionName: string; searching: boolean }>()

const auth = useAuthStore()
const sectionLinks = ref<Section[]>([])
const featureSlugs = ['literature', 'street-landscape', 'regional-food', 'sim-racing', 'figures', 'voice-actor']
const featuredSections = computed(() => {
  if (props.sectionId || props.searching) return []
  return featureSlugs.flatMap(slug => {
    const section = sectionLinks.value.find(item => item.slug === slug)
    const artwork = sectionArtwork(slug)
    return section && artwork ? [{ section, artwork }] : []
  })
})
const otherSections = computed(() => sectionLinks.value
  .filter(section => !featuredSections.value.some(feature => feature.section.id === section.id)).slice(0, 6))

onMounted(async () => {
  try {
    sectionLinks.value = (await listSections({ size: 20 }, homeOverviewEnabled)).items
  } catch {
    sectionLinks.value = []
  }
})
</script>

<template>
  <aside class="discover-context" aria-label="讨论索引">
    <nav v-if="featuredSections.length" class="section-showcase ui-panel" aria-label="分区插画入口">
      <router-link v-for="{ section, artwork } in featuredSections" :key="section.id"
        :to="{ name: 'discover', query: { sectionId: section.id, page: 1 } }" class="section-showcase__link">
        <img class="section-showcase__art" :src="artwork" alt="" width="100" height="56" decoding="async" />
        <span>{{ section.name }}</span>
      </router-link>
    </nav>
    <PopularTagsPanel :sections="sectionLinks" :section-name="currentSectionName" />
    <nav v-if="!sectionId && sectionLinks.length" class="discovery-sections ui-panel" aria-label="分区快捷入口">
      <router-link to="/sections" class="all-sections">全部分区<UiIcon name="next" /></router-link>
      <ul>
        <li v-for="section in otherSections" :key="section.id">
          <router-link :to="{ name: 'discover', query: { sectionId: section.id, page: 1 } }">
            <span>{{ section.name }}</span><UiIcon name="next" />
          </router-link>
        </li>
      </ul>
    </nav>
    <FollowingFeedPanel v-if="auth.isLoggedIn" :prefer-home-overview="homeOverviewEnabled" hide-empty />
    <RecentVisitsPanel v-if="auth.isLoggedIn" hide-empty />
  </aside>
</template>

<style scoped>
.discover-context { min-width: 0; display: grid; gap: 14px; }
.discover-context :deep(.sidebar-section) { border: 1px solid var(--ui-border); border-radius: var(--ui-radius); background: var(--ui-surface); }
.section-showcase {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1px;
  background: var(--ui-border);
  overflow: hidden;
}
.section-showcase__link {
  display: grid;
  min-height: 84px;
  align-content: center;
  justify-items: center;
  gap: 3px;
  padding: 6px 4px;
  background: var(--ui-surface);
  text-align: center;
  font-size: .75rem;
  font-weight: 650;
}
.section-showcase__link:last-child:nth-child(odd) { grid-column: 1 / -1; }
.section-showcase__art { width: min(92%, 100px); height: 54px; object-fit: contain; }
.dark .section-showcase__art { opacity: .82; }
.section-showcase__link:is(:hover, :focus-visible) { background: var(--ui-subtle); color: var(--ui-accent); }
@media (prefers-reduced-motion: no-preference) {
  .section-showcase__art { transition: transform 180ms ease-out; }
  .section-showcase__link:is(:hover, :focus-visible) .section-showcase__art { transform: translateY(-2px); }
}
@media (forced-colors: active) {
  .section-showcase__link { min-height: 44px; }
  .section-showcase__art { display: none; }
}
.discovery-sections { padding: 12px 14px; }
.discovery-sections li + li { border-top: 1px solid var(--ui-border); }
.discovery-sections li a { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: 40px; font-size: .875rem; }
.discovery-sections svg { flex: none; width: 15px; height: 15px; color: var(--ui-muted); }
.discovery-sections a:hover { color: var(--ui-accent); }
.all-sections { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: 36px; border-bottom: 1px solid var(--ui-border); color: var(--ui-accent); font-size: .8rem; font-weight: 650; }
</style>
