import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import SettingsSecurity from '../SettingsSecurity.vue'

const mocks = vi.hoisted(() => ({
  contacts: vi.fn(),
  sessions: vi.fn(),
  identity: vi.fn(),
  request: vi.fn(),
  confirm: vi.fn(),
  logout: vi.fn(),
  replace: vi.fn(),
  token: 'account-token',
  generation: 1,
}))

vi.mock('vue-router', () => ({ useRouter: () => ({ replace: mocks.replace }) }))
vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({
    get token() { return mocks.token },
    getAuthGeneration: () => mocks.generation,
    logout: mocks.logout,
  }),
}))
vi.mock('@/utils/authStorage', () => ({
  getStoredAccessToken: () => mocks.token,
  hasRealToken: (token: string) => Boolean(token),
}))
vi.mock('@/api/security', () => ({
  getSecurityContacts: mocks.contacts,
  getSecuritySessions: mocks.sessions,
  requestSecurityContactIdentityCode: mocks.identity,
  requestSecurityContact: mocks.request,
  confirmSecurityContact: mocks.confirm,
  revokeCurrentSecuritySession: vi.fn(),
  revokeSecuritySession: vi.fn(),
}))

describe('security contact changes', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    mocks.token = 'account-token'
    mocks.generation = 1
    mocks.contacts.mockResolvedValue({ email: null, emailVerified: false, phone: '13900001234', phoneVerified: true })
    mocks.sessions.mockResolvedValue({ sessions: [], currentTracked: true })
  })

  it('uses the verified phone to prove identity before confirming the new email', async () => {
    const wrapper = mount(SettingsSecurity, { global: { stubs: { RouterLink: true } } })
    await flushPromises()
    await wrapper.get('#settings-security-email-change').trigger('click')
    await wrapper.get('#settings-security-contact-value').setValue('new@example.test')
    await wrapper.get('#settings-security-identity-method').setValue('phone')
    await wrapper.get('#settings-security-identity-request').trigger('click')
    await flushPromises()
    expect(mocks.identity).toHaveBeenCalledWith('email', 'phone')
    expect(mocks.request).not.toHaveBeenCalled()
    await wrapper.get('#settings-security-identity-code').setValue('123456')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(mocks.request).toHaveBeenCalledWith('email', 'new@example.test', { phoneCode: '123456' })
    expect(mocks.confirm).not.toHaveBeenCalled()
    expect(mocks.logout).not.toHaveBeenCalled()
    expect(wrapper.find('#settings-security-identity-code').exists()).toBe(false)
    await wrapper.get('#settings-security-contact-code').setValue('87654321')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(mocks.confirm).toHaveBeenCalledWith('email', 'new@example.test', '87654321')
    expect(mocks.logout).toHaveBeenCalledWith({ localOnly: true })
    wrapper.unmount()
  })

  it('ignores an identity-code response after the initiating session changes', async () => {
    let finish!: () => void
    mocks.identity.mockReturnValue(new Promise<void>(resolve => { finish = resolve }))
    const wrapper = mount(SettingsSecurity, { global: { stubs: { RouterLink: true } } })
    await flushPromises()
    await wrapper.get('#settings-security-email-change').trigger('click')
    await wrapper.get('#settings-security-identity-method').setValue('phone')
    await wrapper.get('#settings-security-identity-request').trigger('click')
    mocks.token = 'new-account-token'
    mocks.generation += 1
    finish()
    await flushPromises()
    expect(wrapper.find('#settings-security-identity-code').exists()).toBe(false)
    expect(mocks.request).not.toHaveBeenCalled()
    wrapper.unmount()
  })
})
