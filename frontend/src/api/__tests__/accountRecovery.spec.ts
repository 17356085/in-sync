import { afterEach, describe, expect, it } from 'vitest'
import api from '../client'
import { confirmPasswordReset, requestPasswordReset } from '../auth'
import {
  confirmRecoveryEmailVerification,
  getRecoveryEmail,
  requestRecoveryEmailVerification,
} from '../settings'

const originalAdapter = api.defaults.adapter

afterEach(() => {
  api.defaults.adapter = originalAdapter
  localStorage.clear()
})

describe('account recovery transport contracts', () => {
  it('sends the public reset request and requires 202', async () => {
    let payload: unknown
    api.defaults.adapter = async config => {
      payload = typeof config.data === 'string' ? JSON.parse(config.data) : config.data
      return { config, data: '', headers: {}, status: 202, statusText: 'Accepted' }
    }

    await requestPasswordReset({ email: ' User@Example.com ' })

    expect(payload).toEqual({ email: 'user@example.com' })
  })

  it('requires 204 for reset confirmation and recovery confirmation', async () => {
    const requests: Array<{ url?: string; data?: unknown }> = []
    api.defaults.adapter = async config => {
      requests.push({
        url: config.url,
        data: typeof config.data === 'string' ? JSON.parse(config.data) : config.data,
      })
      return { config, data: '', headers: {}, status: 204, statusText: 'No Content' }
    }

    await confirmPasswordReset({ email: 'user@example.com', code: '12345678', newPassword: 'NewPassword1' })
    await confirmRecoveryEmailVerification('87654321')

    expect(requests).toEqual([
      { url: '/auth/password-reset/confirm', data: { email: 'user@example.com', code: '12345678', newPassword: 'NewPassword1' } },
      { url: '/users/me/recovery-email/confirm', data: { code: '87654321' } },
    ])
  })

  it('normalizes the authenticated recovery email DTO and request payload', async () => {
    localStorage.setItem('accessToken', 'recovery-session')
    const requests: Array<{ url?: string; data?: unknown }> = []
    api.defaults.adapter = async config => {
      requests.push({
        url: config.url,
        data: typeof config.data === 'string' ? JSON.parse(config.data) : config.data,
      })
      if (config.method === 'get') {
        return { config, data: { email: 'recover@example.com', verified: false }, headers: {}, status: 200, statusText: 'OK' }
      }
      return { config, data: '', headers: {}, status: 202, statusText: 'Accepted' }
    }

    await expect(getRecoveryEmail()).resolves.toEqual({ email: 'recover@example.com', verified: false })
    await requestRecoveryEmailVerification('CurrentPassword1')

    expect(requests[1]).toEqual({ url: '/users/me/recovery-email/request', data: { currentPassword: 'CurrentPassword1' } })
  })

  it('rejects a malformed recovery email status instead of inventing values', async () => {
    api.defaults.adapter = async config => ({ config, data: { email: 42, verified: false }, headers: {}, status: 200, statusText: 'OK' })

    await expect(getRecoveryEmail()).rejects.toThrow('找回邮箱状态响应无效')
  })
})
