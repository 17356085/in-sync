import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const apiMocks = vi.hoisted(() => ({
  getRecoveryEmail: vi.fn(),
  requestRecoveryEmailVerification: vi.fn(),
  confirmRecoveryEmailVerification: vi.fn(),
}))

vi.mock('@/api/settings', () => apiMocks)

import SettingsRecoveryEmail from '../SettingsRecoveryEmail.vue'

async function mountPage(): Promise<{ wrapper: ReturnType<typeof mount>; router: Router }> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/settings/recovery-email', name: 'settings-recovery-email', component: SettingsRecoveryEmail },
      { path: '/settings', name: 'settings', component: { template: '<div>settings</div>' } },
    ],
  })
  await router.push('/settings/recovery-email')
  await router.isReady()
  const wrapper = mount(SettingsRecoveryEmail, { global: { plugins: [router] } })
  await flushPromises()
  return { wrapper, router }
}

describe('recovery email verification page', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    apiMocks.getRecoveryEmail.mockReset()
    apiMocks.requestRecoveryEmailVerification.mockReset()
    apiMocks.confirmRecoveryEmailVerification.mockReset()
    apiMocks.getRecoveryEmail.mockResolvedValue({ email: 'recover@example.com', verified: false })
    apiMocks.requestRecoveryEmailVerification.mockResolvedValue(undefined)
    apiMocks.confirmRecoveryEmailVerification.mockResolvedValue(undefined)
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('requires the current password, clears it after acceptance, and confirms an eight-digit code', async () => {
    const { wrapper } = await mountPage()
    expect(wrapper.get('#settings-recovery-email-current-password')).toBeTruthy()

    await wrapper.get('form').trigger('submit')
    expect(apiMocks.requestRecoveryEmailVerification).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('请输入当前密码')

    await wrapper.get('#settings-recovery-email-current-password').setValue('CurrentPassword1')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(apiMocks.requestRecoveryEmailVerification).toHaveBeenCalledWith('CurrentPassword1')
    expect((wrapper.get('#settings-recovery-email-current-password').element as HTMLInputElement).value).toBe('')
    expect(wrapper.text()).toContain('已申请发送验证码至 recover@example.com')
    expect(wrapper.get('#settings-recovery-email-code').attributes('maxlength')).toBe('8')

    await wrapper.get('#settings-recovery-email-code').setValue('12345678')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(apiMocks.confirmRecoveryEmailVerification).toHaveBeenCalledWith('12345678')
    expect(wrapper.text()).toContain('找回邮箱验证成功')
    expect(wrapper.find('#settings-recovery-email-code').exists()).toBe(false)
    wrapper.unmount()
  })
})
