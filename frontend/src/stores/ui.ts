import { defineStore } from 'pinia'
import { ref, watch } from 'vue'

export const useUIStore = defineStore('ui', () => {
  // State
  const dynamicBackgroundEnabled = ref<boolean>(false)
  const communityIllustrationsEnabled = ref(true)
  const illustrationKey = 'ui.communityIllustrationsEnabled'
  const storageKey = 'ui.dynamicBackgroundEnabled'

  // Initialize
  try {
    const raw = localStorage.getItem(storageKey)
    dynamicBackgroundEnabled.value = raw === '1' || raw === 'true'
    const illustrations = localStorage.getItem(illustrationKey)
    communityIllustrationsEnabled.value = illustrations !== '0' && illustrations !== 'false'
  } catch (_) {}

  // Persistence
  watch(dynamicBackgroundEnabled, (val: boolean) => {
    try { localStorage.setItem(storageKey, val ? '1' : '0') } catch (_) {}
  })

  watch(communityIllustrationsEnabled, (enabled) => {
    try { localStorage.setItem(illustrationKey, enabled ? '1' : '0') } catch (_) {}
  })

  function setCommunityIllustrationsEnabled(enabled: boolean): void {
    communityIllustrationsEnabled.value = enabled
  }

  // Actions
  function setDynamicBackgroundEnabled(val: boolean): void {
    dynamicBackgroundEnabled.value = !!val
  }

  return {
    communityIllustrationsEnabled,
    setCommunityIllustrationsEnabled,
    dynamicBackgroundEnabled,
    setDynamicBackgroundEnabled,
  }
})
