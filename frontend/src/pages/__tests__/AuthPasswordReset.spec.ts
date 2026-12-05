import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const apiMocks = vi.hoisted(() => ({
  requestPasswordReset: vi.fn(),
  confirmPasswordReset: vi.fn(),
}))

vi.mock('@/api/auth', () => apiMocks)

import AuthPasswordReset from '../AuthPasswordReset.vue'

async function mountPage(): Promise<{ wrapper: ReturnType<typeof mount>; router: Router }> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/auth/password-reset', name: 'auth-password-reset', component: AuthPasswordReset },
      { path: '/discover', name: 'discover', component: { template: '<div>discover</div>' } },
    ],
  })
  await router.push('/auth/password-reset')
  await router.isReady()
  const wrapper = mount(AuthPasswordReset, { global: { plugins: [router] } })
  await flushPromises()
  return { wrapper, router }
}

describe('password reset page', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    apiMocks.requestPasswordReset.mockReset()
    apiMocks.confirmPasswordReset.mockReset()
    apiMocks.requestPasswordReset.mockResolvedValue(undefined)
    apiMocks.confirmPasswordReset.mockResolvedValue(undefined)
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('uses generic reset acknowledgement, an eight-digit code, and a sixty-second resend cooldown', async () => {
    const { wrapper } = await mountPage()
    await wrapper.get('#password-reset-email').setValue('User@Example.com')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(apiMocks.requestPasswordReset).toHaveBeenCalledWith({ email: 'user@example.com' })
    expect(wrapper.text()).toContain('如果邮箱符合找回条件，我们会向该邮箱发送验证码')
    expect(wrapper.get('#password-reset-resend').attributes('disabled')).toBeDefined()
    expect(wrapper.get('#password-reset-code').attributes('maxlength')).toBe('8')

    vi.advanceTimersByTime(60_000)
    await flushPromises()
    expect(wrapper.get('#password-reset-resend').attributes('disabled')).toBeUndefined()
    wrapper.unmount()
  })

  it('shows a generic invalid-code error and clears secrets after success', async () => {
    const { wrapper } = await mountPage()
    await wrapper.get('#password-reset-email').setValue('user@example.com')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    vi.advanceTimersByTime(60_000)
    await flushPromises()

    apiMocks.confirmPasswordReset.mockRejectedValueOnce({ response: { status: 400, data: { message: '具体账号信息不应显示' } } })
    await wrapper.get('#password-reset-code').setValue('12345678')
    await wrapper.get('#password-reset-new-password').setValue('NewPassword1')
    await wrapper.get('#password-reset-confirm-password').setValue('NewPassword1')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('验证码无效或已过期，请重新获取')
    expect(wrapper.text()).not.toContain('具体账号信息不应显示')

    apiMocks.confirmPasswordReset.mockResolvedValueOnce(undefined)
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('密码已重置，请使用新密码重新登录。')
    expect(wrapper.find('#password-reset-code').exists()).toBe(false)
    wrapper.unmount()
  })
})
