<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import type { Member, MuteDuration, Person, Preview } from '@/api/chat'
import UiIcon from '@/components/UiIcon.vue'
import ChatAvatar from './ChatAvatar.vue'

const props = withDefaults(defineProps<{
  group: Preview
  members: Member[]
  currentUserId: number
  owner: boolean
  canInvite: boolean
  busy: boolean
  loading: boolean
  error: string
  actionError: string
  muteReady: boolean
  muteActive: boolean
  muteDescription: string
  muteMenuOpen: boolean
  inviteOpen: boolean
}>(), {
  error: '',
  actionError: '',
  muteDescription: '',
})

const emit = defineEmits<{
  (event: 'close'): void
  (event: 'retry'): void
  (event: 'invite'): void
  (event: 'toggle-mute'): void
  (event: 'mute', duration: MuteDuration): void
  (event: 'unmute'): void
  (event: 'transfer', person: Person): void
  (event: 'remove', id: number): void
  (event: 'dissolve'): void
}>()

const search = ref('')
const searchOpen = ref(false)
const searchInput = ref<HTMLInputElement | null>(null)
const keyword = computed(() => search.value.trim().toLocaleLowerCase())
const joinedMembers = computed(() => props.members.filter(member => member.state === 'JOINED'))
const pendingMembers = computed(() => props.members.filter(member => member.state === 'INVITED'))
const filteredJoinedMembers = computed(() => filterMembers(joinedMembers.value))
const filteredPendingMembers = computed(() => filterMembers(pendingMembers.value))
const manageableMembers = computed(() => joinedMembers.value.filter(member => member.user.id !== props.currentUserId))
const canLeave = computed(() => props.currentUserId > 0 && (!props.owner || (!props.loading && !props.error && joinedMembers.value.length <= 1)))
const leaveDisabledReason = computed(() => props.owner && joinedMembers.value.length > 1 ? '请先转让群主，再退出群聊' : '')

function filterMembers(source: Member[]) {
  if (!keyword.value) return source
  return source.filter(member => member.user.name.toLocaleLowerCase().includes(keyword.value))
}

function isOwner(member: Member) {
  return member.user.id === props.group.ownerId
}

async function toggleSearch() {
  searchOpen.value = !searchOpen.value
  if (!searchOpen.value) {
    search.value = ''
    return
  }
  await nextTick()
  searchInput.value?.focus()
}

function remove(id: number) {
  emit('remove', id)
}
</script>

<template>
  <aside id="group-details" class="group-details" aria-labelledby="group-details-title">
    <header class="group-details__header">
      <button type="button" class="ui-icon-button group-details__back" aria-label="返回会话" title="返回会话" @click="emit('close')">
        <UiIcon name="back" /><span class="sr-only">返回会话</span>
      </button>
      <h2 id="group-details-title" class="group-details__heading" tabindex="-1">群聊详情</h2>
      <button type="button" class="ui-icon-button group-details__close" aria-label="关闭群聊详情" title="关闭群聊详情" @click="emit('close')">
        <UiIcon name="close" /><span class="sr-only">关闭群聊详情</span>
      </button>
    </header>

    <div class="group-details__body ui-scroll-on-interaction">
      <section class="group-details__identity" aria-labelledby="group-details-name">
        <h3 id="group-details-name" class="truncate text-base font-semibold" :title="group.title">{{ group.title }}</h3>
      </section>

      <section class="group-details__section" aria-labelledby="group-details-members-title">
        <div class="group-details__section-heading">
          <h3 id="group-details-members-title" class="font-medium">
            群成员 <span v-if="!loading && !error" class="ui-muted text-xs">({{ joinedMembers.length }})</span>
          </h3>
          <button v-if="!loading && !error" type="button" class="ui-icon-button group-details__search-button"
            aria-controls="group-member-search" :aria-expanded="searchOpen" aria-label="搜索成员" title="搜索成员" @click="toggleSearch">
            <UiIcon :name="searchOpen ? 'close' : 'search'" />
          </button>
        </div>

        <input v-if="searchOpen" id="group-member-search" ref="searchInput" v-model="search"
          class="ui-field" type="search" autocomplete="off" aria-label="搜索成员" placeholder="搜索成员姓名" />

        <div v-if="loading" class="group-details__loading" role="status" aria-live="polite">
          <span v-for="index in 4" :key="index" class="group-details__skeleton"></span>
          <span class="sr-only">正在加载群成员…</span>
        </div>
        <div v-else-if="error" class="group-details__error" role="alert">
          <p class="ui-error">{{ error }}</p>
          <button type="button" class="ui-button" :disabled="busy" @click="emit('retry')"><UiIcon name="refresh" />重试</button>
        </div>
        <template v-else>
          <div class="group-details__member-grid">
            <RouterLink v-for="member in filteredJoinedMembers" :key="member.user.id" :to="'/users/' + member.user.id" class="group-details__member">
              <ChatAvatar class="group-details__member-avatar" :name="member.user.name" :url="member.user.avatarUrl" />
              <span class="group-details__member-copy min-w-0">
                <strong class="truncate" :title="member.user.name">{{ member.user.name }}</strong>
                <span v-if="isOwner(member)" class="group-details__owner-label">群主</span>
              </span>
            </RouterLink>
            <button v-if="canInvite && !keyword" type="button" class="group-details__member group-details__member--invite" :disabled="busy"
              aria-controls="group-invite-panel" :aria-expanded="inviteOpen" @click="emit('invite')">
              <span class="group-details__member-icon"><UiIcon name="plus" /></span>
              <span class="group-details__member-copy"><strong>邀请好友</strong></span>
            </button>
          </div>
          <p v-if="!filteredJoinedMembers.length" class="ui-muted text-sm">
            {{ keyword ? '未找到成员' : '暂无成员' }}
          </p>
        </template>
      </section>

      <section v-if="!loading && !error && filteredPendingMembers.length" class="group-details__section" aria-labelledby="group-details-pending-title">
        <div class="group-details__section-heading">
          <div>
            <h3 id="group-details-pending-title" class="font-medium">待加入</h3>
          </div>
        </div>
        <div class="group-details__pending-list">
          <div v-for="member in filteredPendingMembers" :key="member.user.id" class="group-details__pending-member">
            <ChatAvatar class="group-details__member-avatar" :name="member.user.name" :url="member.user.avatarUrl" />
            <div class="group-details__member-copy min-w-0">
              <strong class="truncate" :title="member.user.name">{{ member.user.name }}</strong>
            </div>
            <button v-if="owner" type="button" class="ui-button" :disabled="busy" @click="remove(member.user.id)">取消邀请</button>
          </div>
        </div>
      </section>

      <div v-if="inviteOpen && $slots.invite" class="group-details__section group-details__invite">
        <slot name="invite" />
      </div>

      <div class="group-details__settings">
        <button type="button" class="group-details__option" :disabled="busy || !muteReady" aria-controls="group-details-mute-menu"
          :aria-expanded="muteMenuOpen" :aria-pressed="muteActive" aria-label="消息免打扰设置" @click="emit('toggle-mute')">
          <span class="group-details__option-label"><UiIcon :name="muteActive ? 'bellOff' : 'bell'" />消息免打扰</span>
          <span class="ui-muted text-xs">{{ !muteReady ? '读取中…' : muteActive ? '已开启' : '关闭' }}</span>
          <UiIcon name="chevronRight" class="group-details__chevron" />
        </button>
        <div v-if="muteMenuOpen && muteReady" id="group-details-mute-menu" class="group-details__mute-menu" role="group" aria-label="消息免打扰时长">
          <p v-if="muteActive" class="ui-muted w-full text-xs">{{ muteDescription }}</p>
          <button type="button" class="ui-button" :disabled="busy" @click="emit('mute', 'HOUR')">1 小时</button>
          <button type="button" class="ui-button" :disabled="busy" @click="emit('mute', 'EIGHT_HOURS')">8 小时</button>
          <button type="button" class="ui-button" :disabled="busy" @click="emit('mute', 'DAY')">24 小时</button>
          <button type="button" class="ui-button" :disabled="busy" @click="emit('mute', 'FOREVER')">永久</button>
          <button v-if="muteActive" type="button" class="ui-button" :disabled="busy" @click="emit('unmute')">解除免打扰</button>
        </div>
        <details v-if="owner && manageableMembers.length" class="group-details__owner-management">
          <summary class="group-details__option">
            <span class="group-details__option-label"><UiIcon name="users" />群主管理</span>
            <UiIcon name="chevronRight" class="group-details__chevron" />
          </summary>
          <div class="group-details__management-list">
            <div v-for="member in manageableMembers" :key="member.user.id" class="group-details__management-row">
              <ChatAvatar class="group-details__member-avatar" :name="member.user.name" :url="member.user.avatarUrl" />
              <span class="min-w-0 flex-1 truncate" :title="member.user.name">{{ member.user.name }}</span>
              <button type="button" class="ui-button" :disabled="busy" @click="emit('transfer', member.user)">转让群主</button>
              <button type="button" class="ui-button" :disabled="busy" @click="remove(member.user.id)">移除</button>
            </div>
          </div>
        </details>
        <button v-if="currentUserId > 0" type="button" class="group-details__option" :disabled="busy || !canLeave"
          :title="leaveDisabledReason || undefined" @click="remove(currentUserId)">
          <span class="group-details__option-label"><UiIcon name="logout" />退出群聊</span>
          <span v-if="leaveDisabledReason" class="ui-muted text-xs">需先转让群主</span>
        </button>
        <button v-if="owner" type="button" class="group-details__option group-details__danger-action" :disabled="busy" @click="emit('dissolve')">
          <span class="group-details__option-label"><UiIcon name="trash" />解散群聊</span>
        </button>
      </div>
      <p v-if="actionError" class="ui-error mt-3" role="alert">{{ actionError }}</p>
    </div>
  </aside>
</template>

<style scoped>
.group-details { display: flex; min-width: 0; min-height: 0; flex-direction: column; background: var(--ui-surface); }
.group-details__header { display: flex; flex: none; align-items: center; gap: .5rem; min-height: 3.75rem; padding: .35rem .65rem .35rem 1rem; border-block-end: 1px solid var(--ui-border); }
.group-details__heading { flex: 1; min-width: 0; color: var(--ui-ink); font-size: .9375rem; font-weight: 650; }
.group-details__back { display: none; }
.group-details__body { min-height: 0; overflow: auto; padding: 0 1rem 1rem; }
.group-details__identity { display: none; padding-block: .875rem; border-block-end: 1px solid var(--ui-border); }
.group-details__section { display: grid; gap: .5rem; padding-block: .6rem .875rem; border-block-end: 1px solid var(--ui-border); }
.group-details__section-heading { display: flex; min-height: 2.25rem; align-items: center; justify-content: space-between; font-size: .875rem; }
.group-details__search-button { margin-inline-end: -.35rem; }
.group-details__member-grid, .group-details__loading { display: grid; grid-template-columns: repeat(auto-fill, minmax(3.8rem, 1fr)); gap: .4rem; }
.group-details__member { display: flex; min-width: 0; min-height: 4.5rem; flex-direction: column; align-items: center; gap: .35rem; padding: .35rem .2rem; border-radius: .5rem; text-align: center; }
.group-details__member:hover:not(:disabled) { background: var(--ui-subtle); }
.group-details__member--invite { color: var(--ui-accent); }
.group-details__member-icon, .group-details__member-avatar { display: inline-flex; width: 2.5rem; height: 2.5rem; flex: none; align-items: center; justify-content: center; border-radius: 50%; }
.group-details__member-icon { border: 1px dashed var(--ui-border); background: var(--ui-surface); }
.group-details__member-icon svg { width: 1rem; height: 1rem; }
.group-details__member-avatar { background: var(--ui-accent-soft); color: var(--ui-accent); font-size: .75rem; font-weight: 650; }
.group-details__member-copy { display: grid; max-width: 100%; gap: .1rem; font-size: .75rem; }
.group-details__member-copy > strong { font-weight: 500; }
.group-details__owner-label { color: var(--ui-muted); font-size: .625rem; }
.group-details__skeleton { min-height: 4.5rem; border-radius: .5rem; background: var(--ui-subtle); animation: group-details-pulse 1.5s ease-in-out infinite; }
.group-details__error { display: grid; gap: .55rem; align-items: center; }
.group-details__pending-list { display: grid; gap: .45rem; }
.group-details__pending-member { display: flex; min-width: 0; align-items: center; gap: .55rem; padding: .35rem 0; }
.group-details__pending-member .ui-button { flex: none; min-height: 1.8rem; padding: .15rem .4rem; font-size: .7rem; }
.group-details__invite :deep(.messages__invite-panel) { max-height: none; padding: 0; border: 0; }
.group-details__mute-menu { display: flex; flex-wrap: wrap; gap: .4rem; padding-block-end: .65rem; }
.group-details__mute-menu .ui-button { min-height: 2rem; padding: .25rem .5rem; font-size: .75rem; }
.group-details__settings > * + * { border-block-start: 1px solid var(--ui-border); }
.group-details__option {
  display: flex;
  width: 100%;
  min-height: 2.75rem;
  align-items: center;
  gap: .5rem;
  cursor: pointer;
  font-size: .875rem;
  text-align: start;
}
.group-details__option:hover:not(:disabled) { background: var(--ui-subtle); }
.group-details__option:disabled { color: var(--ui-muted); cursor: default; }
.group-details__option-label { display: flex; flex: 1; align-items: center; gap: .65rem; }
.group-details__option svg { width: 1rem; height: 1rem; color: var(--ui-muted); }
.group-details__owner-management[open] .group-details__chevron, .group-details__option[aria-expanded="true"] .group-details__chevron { rotate: 90deg; }
.group-details__management-list { display: grid; gap: .4rem; padding-block-end: .5rem; }
.group-details__management-row { display: flex; min-width: 0; align-items: center; gap: .45rem; }
.group-details__management-row .group-details__member-avatar { width: 2rem; height: 2rem; }
.group-details__management-row .ui-button { min-height: 2rem; padding: .2rem .4rem; font-size: .7rem; }
.group-details__danger-action, .group-details__danger-action svg { color: var(--ui-danger); }
@keyframes group-details-pulse { 0%, 100% { opacity: .55; } 50% { opacity: .95; } }
@media (prefers-reduced-motion: reduce) { .group-details__skeleton { animation: none; } }
@media (max-width: 1023px) { .group-details__identity { display: block; } }
@media (max-width: 767px) {
  .group-details__header { padding-inline: .75rem; }
  .group-details__back { display: inline-flex; }
  .group-details__close { display: none; }
}
</style>
