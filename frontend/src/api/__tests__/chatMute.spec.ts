import { beforeEach, describe, expect, it, vi } from 'vitest'
import api from '../client'
import { getMute, setMute, unmute } from '../chat'

vi.mock('../client', () => ({
  default: {
    get: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

describe('conversation mute transport', () => {
  beforeEach(() => vi.clearAllMocks())

  it('reads mute status from the conversation endpoint', async () => {
    const status = { muted: true, mutedUntil: '2026-11-27T00:00:00Z' }
    vi.mocked(api.get).mockResolvedValue({ data: status })

    await expect(getMute(42)).resolves.toEqual(status)
    expect(api.get).toHaveBeenCalledWith('/chat/conversations/42/mute')
  })

  it.each([
    ['HOUR'], ['EIGHT_HOURS'], ['DAY'], ['FOREVER'],
  ] as const)('writes the %s duration without dropping the response', async duration => {
    const status = { muted: true, mutedUntil: duration === 'FOREVER' ? null : '2026-11-27T00:00:00Z' }
    vi.mocked(api.put).mockResolvedValue({ data: status })

    await expect(setMute(42, duration)).resolves.toEqual(status)
    expect(api.put).toHaveBeenCalledWith('/chat/conversations/42/mute', { duration })
  })

  it('uses DELETE for unmute and accepts a 204-style empty response', async () => {
    vi.mocked(api.delete).mockResolvedValue({ status: 204 })

    await expect(unmute(42)).resolves.toBeUndefined()
    expect(api.delete).toHaveBeenCalledWith('/chat/conversations/42/mute')
  })
})
