import api from './client'
import type { OAuthProvider } from '@/types'

export type LoginCodeChannel = 'phone' | 'email'

export interface LoginOptions {
  codeChannels: LoginCodeChannel[]
  oauthProviders: OAuthProvider[]
}

const supportedCodeChannels: LoginCodeChannel[] = ['phone', 'email']
const supportedOAuthProviders: OAuthProvider[] = ['github', 'google', 'apple', 'wechat']

export async function getLoginOptions(signal: AbortSignal): Promise<LoginOptions> {
  if (import.meta.env.VITE_USE_API_MOCK === 'true') {
    return { codeChannels: supportedCodeChannels, oauthProviders: [] }
  }
  const response = await api.get<Partial<LoginOptions>>('/auth/login-options', { signal, timeout: 3000 })
  const { codeChannels, oauthProviders } = response.data ?? {}
  return {
    codeChannels: Array.isArray(codeChannels) ? supportedCodeChannels.filter(channel => codeChannels.includes(channel)) : [],
    oauthProviders: Array.isArray(oauthProviders) ? supportedOAuthProviders.filter(provider => oauthProviders.includes(provider)) : [],
  }
}
