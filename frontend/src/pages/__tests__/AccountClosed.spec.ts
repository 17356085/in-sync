import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { describe, expect, it } from 'vitest'
import AccountClosed from '../AccountClosed.vue'

async function mountReceipt(state?: { accountClosureConfirmed?: boolean }) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/account-closed', name: 'account-closed', component: AccountClosed },
      { path: '/discover', name: 'discover', component: { template: '<div>discover</div>' } },
    ],
  })
  window.history.replaceState(state || null, '', '/account-closed')
  await router.push({ name: 'account-closed', state })
  await router.isReady()
  const wrapper = mount(AccountClosed, { global: { plugins: [router] } })
  await flushPromises()
  return wrapper
}

describe('account closure receipt', () => {
  it('stays neutral on a fresh direct visit', async () => {
    const wrapper = await mountReceipt()
    expect(wrapper.text()).toContain('此页面仅用于显示已确认的注销结果')
    expect(wrapper.text()).not.toContain('注销请求已提交')
    wrapper.unmount()
  })

  it('shows the receipt only for the confirmed history state', async () => {
    const wrapper = await mountReceipt({ accountClosureConfirmed: true })
    expect(wrapper.text()).toContain('注销请求已提交')
    expect(wrapper.text()).not.toContain('此页面仅用于显示已确认的注销结果')
    wrapper.unmount()
  })
})
