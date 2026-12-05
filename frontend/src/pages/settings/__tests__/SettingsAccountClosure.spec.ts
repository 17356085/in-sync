import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const auth = vi.hoisted(() => ({
  token: 'token-a',
  contextCurrent: true,
  captureAuthOperationContext: vi.fn(() => ({ generation: 1, memoryToken: 'token-a', persistedToken: 'token-a' })),
  isAuthOperationContextCurrent: vi.fn(() => auth.contextCurrent),
  logout: vi.fn(),
}))

const apiMocks = vi.hoisted(() => ({
  requestAccountClosureCode: vi.fn(),
  submitAccountClosure: vi.fn(),
}))

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => auth,
}))

vi.mock('@/utils/authStorage', () => ({
  getStoredAccessToken: () => auth.token,
  hasRealToken: (token?: string | null) => Boolean(token && !token.startsWith('mock-token-')),
}))

vi.mock('@/api/accountData', () => apiMocks)

import SettingsAccountClosure from '../SettingsAccountClosure.vue'

let router: Router

async function mountClosure(verifiedPhone: string | null = null) {
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/settings/data', name: 'settings-account-data', component: SettingsAccountClosure },
      { path: '/account-closed', name: 'account-closed', component: { template: '<div>closed</div>' } },
    ],
  })
  await router.push('/settings/data')
  await router.isReady()
  const wrapper = mount(SettingsAccountClosure, {
    props: { verifiedEmail: 'verified@example.com', verifiedPhone, contactsLoading: false },
    global: { plugins: [router] },
  })
  await flushPromises()
  return wrapper
}

describe('account closure', () => {
  beforeEach(() => {
    auth.token = 'token-a'
    auth.contextCurrent = true
    auth.captureAuthOperationContext.mockClear()
    auth.isAuthOperationContextCurrent.mockClear()
    auth.logout.mockReset()
    apiMocks.requestAccountClosureCode.mockReset().mockResolvedValue(undefined)
    apiMocks.submitAccountClosure.mockReset().mockResolvedValue(undefined)
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('requests and submits a closure-specific SMS proof for the verified phone', async () => {
    const wrapper = await mountClosure('尾号 1234 的手机号')
    await wrapper.get('input[value="phone"]').setValue(true)
    await wrapper.get('#settings-account-closure-confirmation').setValue('注销账号')
    await wrapper.get('#settings-account-closure-request-code').trigger('click')
    await flushPromises()
    expect(apiMocks.requestAccountClosureCode).toHaveBeenCalledWith('token-a', 'phone')
    await wrapper.get('#settings-account-closure-phone-code').setValue('123456')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(apiMocks.submitAccountClosure).toHaveBeenCalledWith('token-a', {
      confirmation: '注销账号',
      phoneCode: '123456',
    })
    expect(auth.logout).toHaveBeenCalledWith({ localOnly: true })
    wrapper.unmount()
  })

  it('does not request closure until the exact confirmation text is entered', async () => {
    const wrapper = await mountClosure()
    await wrapper.get('#settings-account-closure-current-password').setValue('CurrentPassword1')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(apiMocks.submitAccountClosure).not.toHaveBeenCalled()
    expect(auth.logout).not.toHaveBeenCalled()
    expect(wrapper.get('[role="alert"]').text()).toContain('注销账号')
    wrapper.unmount()
  })

  it('uses the exact password payload and logs out only after a confirmed 202', async () => {
    let resolveClosure!: () => void
    apiMocks.submitAccountClosure.mockReturnValueOnce(new Promise<void>((resolve) => { resolveClosure = resolve }))
    const wrapper = await mountClosure()
    await wrapper.get('#settings-account-closure-confirmation').setValue('注销账号')
    await wrapper.get('#settings-account-closure-current-password').setValue('CurrentPassword1')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(apiMocks.submitAccountClosure).toHaveBeenCalledWith('token-a', {
      confirmation: '注销账号',
      currentPassword: 'CurrentPassword1',
    })
    expect(auth.logout).not.toHaveBeenCalled()

    resolveClosure()
    await flushPromises()
    expect(auth.logout).toHaveBeenCalledWith({ localOnly: true })
    expect(router.currentRoute.value.name).toBe('account-closed')
    expect((window.history.state as { accountClosureConfirmed?: boolean } | null)?.accountClosureConfirmed).toBe(true)
    wrapper.unmount()
  })

  it('uses the exact email-code payload after requesting a code', async () => {
    const wrapper = await mountClosure()
    await wrapper.get('input[value="email"]').setValue(true)
    await wrapper.get('#settings-account-closure-confirmation').setValue('注销账号')
    await wrapper.get('#settings-account-closure-request-code').trigger('click')
    await flushPromises()

    expect(apiMocks.requestAccountClosureCode).toHaveBeenCalledWith('token-a', 'email')
    await wrapper.get('#settings-account-closure-email-code').setValue('12345678')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(apiMocks.submitAccountClosure).toHaveBeenCalledWith('token-a', {
      confirmation: '注销账号',
      emailCode: '12345678',
    })
    expect(auth.logout).toHaveBeenCalledWith({ localOnly: true })
    wrapper.unmount()
  })
})
