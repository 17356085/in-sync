<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { listSections } from '@/api/sections'
import { homeOverviewEnabled } from '@/api/homeOverview'
import { useAuthStore } from '@/stores/auth'
import PopularTagsPanel from '@/components/sidebar/PopularTagsPanel.vue'
import FollowingFeedPanel from '@/components/sidebar/FollowingFeedPanel.vue'
import RecentVisitsPanel from '@/components/sidebar/RecentVisitsPanel.vue'
import UiIcon from '@/components/UiIcon.vue'
import type { Id, Section } from '@/types'

defineProps<{ sectionId: Id | null; currentSectionName: string }>()

const auth = useAuthStore()
const sectionLinks = ref<Section[]>([])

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
    <PopularTagsPanel :sections="sectionLinks" :section-name="currentSectionName" />
    <section v-if="!sectionId && sectionLinks.length" class="discovery-sections ui-panel" aria-labelledby="discovery-sections-title">
      <h2 id="discovery-sections-title">浏览分区</h2>
      <ul>
        <li v-for="section in sectionLinks.slice(0, 6)" :key="section.id">
          <router-link :to="{ name: 'discover', query: { sectionId: section.id, page: 1 } }">
            <span>{{ section.name }}</span><UiIcon name="next" />
          </router-link>
        </li>
      </ul>
      <router-link to="/sections" class="all-sections">全部分区</router-link>
    </section>
    <FollowingFeedPanel v-if="auth.isLoggedIn" :prefer-home-overview="homeOverviewEnabled" hide-empty />
    <RecentVisitsPanel v-if="auth.isLoggedIn" hide-empty />
  </aside>
</template>

<style scoped>
.discover-context { min-width: 0; display: grid; gap: 14px; }
.discover-context :deep(.sidebar-section) { border: 1px solid var(--ui-border); border-radius: var(--ui-radius); background: var(--ui-surface); }
.discovery-sections { padding: 12px 14px; }
.discovery-sections h2 { margin-bottom: 6px; color: var(--ui-muted); font-size: .75rem; font-weight: 700; }
.discovery-sections li + li { border-top: 1px solid var(--ui-border); }
.discovery-sections li a { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: 40px; font-size: .875rem; }
.discovery-sections li svg { flex: none; width: 15px; height: 15px; color: var(--ui-muted); }
.discovery-sections a:hover { color: var(--ui-accent); }
.all-sections { display: inline-flex; align-items: center; min-height: 36px; color: var(--ui-accent); font-size: .75rem; font-weight: 600; }
</style>
