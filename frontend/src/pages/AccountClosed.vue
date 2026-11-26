<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const confirmed = computed(() => route.name === 'account-closed'
  && typeof window !== 'undefined'
  && window.history.state?.accountClosureConfirmed === true)
</script>

<template>
  <section class="ui-page account-closed-page">
    <div class="ui-panel account-closed-panel" :data-confirmed="confirmed ? 'true' : 'false'">
      <div class="account-closed-icon" :class="confirmed ? 'account-closed-success' : 'account-closed-neutral'" aria-hidden="true">
        <svg v-if="confirmed" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M20 6 9 17l-5-5" stroke-linecap="round" stroke-linejoin="round" /></svg>
        <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M12 8v4m0 4h.01" stroke-linecap="round" /><circle cx="12" cy="12" r="9" /></svg>
      </div>
      <p class="account-closed-kicker">账户状态</p>
      <h1 class="ui-title">{{ confirmed ? '注销请求已提交' : '账户注销' }}</h1>
      <p role="status" aria-live="polite" class="account-closed-message">
        {{ confirmed ? '你已退出登录。账号注销和相关服务收尾工作将继续处理。' : '此页面仅用于显示已确认的注销结果。' }}
      </p>
      <router-link to="/discover" class="ui-button">返回首页</router-link>
    </div>
  </section>
</template>

<style scoped>
.account-closed-page { display: flex; min-height: 60vh; max-width: 560px; margin-inline: auto; align-items: center; justify-content: center; }
.account-closed-panel { display: grid; width: 100%; justify-items: center; gap: 10px; padding: 32px 28px; text-align: center; }
.account-closed-icon { display: grid; width: 48px; height: 48px; place-items: center; border-radius: 12px; }
.account-closed-icon svg { width: 24px; height: 24px; }
.account-closed-success { color: #047857; background: #d1fae5; }
.account-closed-neutral { color: var(--ui-muted); background: var(--ui-subtle); }
.dark .account-closed-success { color: #a7f3d0; background: #064e3b; }
.account-closed-kicker { color: var(--ui-accent); font-size: .75rem; font-weight: 700; }
.account-closed-message { max-width: 42ch; color: var(--ui-muted); font-size: .875rem; line-height: 1.6; }
@media (max-width: 520px) {
  .account-closed-panel { padding: 26px 18px; }
  .account-closed-panel > .ui-button { width: 100%; }
}
</style>
