<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const confirmed = computed(() => route.name === 'account-closed'
  && typeof window !== 'undefined'
  && window.history.state?.accountClosureConfirmed === true)
</script>

<template>
  <section class="ui-page mx-auto max-w-xl px-4 py-10">
    <div class="ui-panel space-y-4 p-5 sm:p-6">
      <h1 class="ui-title">{{ confirmed ? '注销请求已提交' : '账户注销' }}</h1>
      <p role="status" aria-live="polite" class="text-sm">
        {{ confirmed ? '你已退出登录。账号注销和相关服务收尾工作将继续处理。' : '此页面仅用于显示已确认的注销结果。' }}
      </p>
      <router-link to="/discover" class="ui-button inline-flex">返回首页</router-link>
    </div>
  </section>
</template>
