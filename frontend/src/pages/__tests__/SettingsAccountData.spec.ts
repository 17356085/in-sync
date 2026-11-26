import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const auth = vi.hoisted(() => ({
  token: 'token-a',
  contextCurrent: true,
  captureAuthOperationContext: vi.fn(() => ({ generation: 1, memoryToken: 'token-a', persistedToken: 'token-a' })),
  isAuthOperationContextCurrent: vi.fn(() => auth.contextCurrent),
}))

const apiMocks = vi.hoisted(() => ({
  getVerifiedAccountEmail: vi.fn(),
  requestAccountExportEmailCode: vi.fn(),
  submitAccountExport: vi.fn(),
  getChatAccountExport: vi.fn(),
  getNotificationsAccountExport: vi.fn(),
  requestAccountClosureEmailCode: vi.fn(),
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

import SettingsAccountData from '../SettingsAccountData.vue'

const coreJson = '{"schemaVersion":1,"generatedAt":"2026-11-26T00:00:00Z","identity":{"id":9007199254740993123},"content":{"items":[]}}'
const chatJson = '{"allowRequests":false,"memberships":[],"sentMessages":[{"id":9007199254740993124}]}'
const notificationsJson = '{"items":[{"id":9007199254740993125}]}'

let router: Router
let objectUrlSpy: ReturnType<typeof vi.spyOn>
let revokeObjectUrlSpy: ReturnType<typeof vi.spyOn>
let anchorClickSpy: ReturnType<typeof vi.spyOn>

async function mountPage() {
  router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/settings/data', name: 'settings-account-data', component: SettingsAccountData },
      { path: '/settings/security', name: 'settings-security', component: { template: '<div>security</div>' } },
    ],
  })
  await router.push('/settings/data')
  await router.isReady()
  const wrapper = mount(SettingsAccountData, { global: { plugins: [router] } })
  await flushPromises()
  return wrapper
}

function readBlob(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result || ''))
    reader.onerror = () => reject(reader.error)
    reader.readAsText(blob)
  })
}

describe('account data export page', () => {
  beforeEach(() => {
    auth.token = 'token-a'
    auth.contextCurrent = true
    auth.captureAuthOperationContext.mockClear()
    auth.isAuthOperationContextCurrent.mockClear()
    apiMocks.getVerifiedAccountEmail.mockReset().mockResolvedValue('verified@example.com')
    apiMocks.requestAccountExportEmailCode.mockReset().mockResolvedValue(undefined)
    apiMocks.submitAccountExport.mockReset().mockResolvedValue(coreJson)
    apiMocks.getChatAccountExport.mockReset().mockResolvedValue(chatJson)
    apiMocks.getNotificationsAccountExport.mockReset().mockResolvedValue(notificationsJson)
    apiMocks.requestAccountClosureEmailCode.mockReset().mockResolvedValue(undefined)
    apiMocks.submitAccountClosure.mockReset().mockResolvedValue(undefined)
    objectUrlSpy = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:account-export')
    revokeObjectUrlSpy = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
    anchorClickSpy = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('submits one password field, reuses its bearer, and preserves raw IDs in the combined download', async () => {
    const wrapper = await mountPage()
    const password = wrapper.get('#settings-account-data-current-password')
    await password.setValue('CurrentPassword1')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(apiMocks.submitAccountExport).toHaveBeenCalledWith('token-a', { currentPassword: 'CurrentPassword1' })
    expect(apiMocks.getChatAccountExport).toHaveBeenCalledWith('token-a')
    expect(apiMocks.getNotificationsAccountExport).toHaveBeenCalledWith('token-a')
    expect((password.element as HTMLInputElement).value).toBe('')
    expect(anchorClickSpy).toHaveBeenCalledTimes(1)
    expect(objectUrlSpy).toHaveBeenCalledTimes(1)
    const [blob] = objectUrlSpy.mock.calls[0] as [Blob]
    const downloaded = await readBlob(blob)
    expect(downloaded).toContain('"core":')
    expect(downloaded).not.toContain('"Core":')
    expect(downloaded).toContain('9007199254740993123')
    expect(downloaded).toContain('9007199254740993124')
    expect(downloaded).toContain('9007199254740993125')
    expect(wrapper.text()).toContain('账户数据已开始下载')
    expect(revokeObjectUrlSpy).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('does not create a file when a service export fails', async () => {
    apiMocks.getNotificationsAccountExport.mockRejectedValueOnce(Object.assign(new Error('notification unavailable'), { response: { status: 503 } }))
    const wrapper = await mountPage()
    await wrapper.get('#settings-account-data-current-password').setValue('CurrentPassword1')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(anchorClickSpy).not.toHaveBeenCalled()
    expect(wrapper.get('[role="alert"]').text()).toContain('聊天或通知服务暂时不可用')
    wrapper.unmount()
  })

  it('stops after identity success when the auth operation is no longer current', async () => {
    let resolveCore!: (value: string) => void
    apiMocks.submitAccountExport.mockReturnValueOnce(new Promise<string>((resolve) => { resolveCore = resolve }))
    const wrapper = await mountPage()
    await wrapper.get('#settings-account-data-current-password').setValue('CurrentPassword1')
    await wrapper.get('form').trigger('submit')
    auth.contextCurrent = false
    resolveCore(coreJson)
    await flushPromises()

    expect(apiMocks.getChatAccountExport).not.toHaveBeenCalled()
    expect(apiMocks.getNotificationsAccountExport).not.toHaveBeenCalled()
    expect(anchorClickSpy).not.toHaveBeenCalled()
    wrapper.unmount()
  })
})
