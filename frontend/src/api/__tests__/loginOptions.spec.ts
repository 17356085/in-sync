import { afterEach, describe, expect, it, vi } from 'vitest'

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('@/api/client', () => ({ default: api }))

import { getLoginOptions } from '../loginOptions'

describe('login options transport', () => {
  afterEach(() => {
    vi.clearAllMocks()
    vi.unstubAllEnvs()
  })

  it('keeps WeChat in the supported OAuth allow-list and drops unknown providers', async () => {
    vi.stubEnv('VITE_USE_API_MOCK', 'false')
    api.get.mockResolvedValue({
      data: {
        codeChannels: ['email', 'sms'],
        oauthProviders: ['wechat', 'unknown', 'github'],
      },
    })

    await expect(getLoginOptions(new AbortController().signal)).resolves.toEqual({
      codeChannels: ['email'],
      oauthProviders: ['github', 'wechat'],
    })
  })
})
