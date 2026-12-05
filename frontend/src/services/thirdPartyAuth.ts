import { setPendingAuthRedirect } from '@/utils/authStorage'
import type { OAuthProvider } from '@/types'
import {
  clearOAuthBrowserProof,
  createOAuthBrowserProof,
  storeOAuthBrowserProof,
} from '@/utils/oauthBrowserProof'

export interface OAuthProviderConfig {
  id: OAuthProvider
  label: string
  enabled: boolean
  authorizeUrl: string
  status: 'ready' | 'planned'
}

export interface OAuthAuthorizeResult {
  ok: boolean
  message: string
  cancelled?: boolean
}

function isEnabled(value: string | undefined, fallback = false): boolean {
  if (value == null || value === '') return fallback
  return String(value).trim().toLowerCase() === 'true'
}

function normalizeBaseUrl(url: string | undefined): string {
  return String(url || '').replace(/\/+$/, '')
}

function buildDefaultAuthorizeUrl(provider: OAuthProvider, allowSameOriginFallback = false): string {
  const apiBase = normalizeBaseUrl(import.meta.env.VITE_API_BASE_URL)
  if (apiBase) return `${apiBase}/auth/oauth/authorize?provider=${provider}`
  return allowSameOriginFallback ? `/api/v1/auth/oauth/authorize?provider=${provider}` : ''
}

function getAuthorizeUrl(provider: OAuthProvider, allowSameOriginFallback = false): string {
  if (provider === 'github') {
    return String(import.meta.env.VITE_AUTH_OAUTH_GITHUB_AUTHORIZE_URL || '').trim() || buildDefaultAuthorizeUrl(provider, allowSameOriginFallback)
  }
  if (provider === 'google') {
    return String(import.meta.env.VITE_AUTH_OAUTH_GOOGLE_AUTHORIZE_URL || '').trim() || buildDefaultAuthorizeUrl(provider, allowSameOriginFallback)
  }
  if (provider === 'apple') {
    return String(import.meta.env.VITE_AUTH_OAUTH_APPLE_AUTHORIZE_URL || '').trim() || buildDefaultAuthorizeUrl(provider, allowSameOriginFallback)
  }
  return String(import.meta.env.VITE_AUTH_OAUTH_WECHAT_AUTHORIZE_URL || '').trim() || buildDefaultAuthorizeUrl(provider, allowSameOriginFallback)
}

export function getOAuthProviderConfigs(availableProviders?: readonly OAuthProvider[]): OAuthProviderConfig[] {
  const serverAuthoritative = availableProviders !== undefined
  const githubEnabled = isEnabled(import.meta.env.VITE_AUTH_OAUTH_GITHUB_ENABLED, false)
  const googleEnabled = isEnabled(import.meta.env.VITE_AUTH_OAUTH_GOOGLE_ENABLED, false)
  const appleEnabled = isEnabled(import.meta.env.VITE_AUTH_OAUTH_APPLE_ENABLED, false)
  const wechatEnabled = isEnabled(import.meta.env.VITE_AUTH_OAUTH_WECHAT_ENABLED, false)
  const isAvailable = (provider: OAuthProvider, legacyEnabled: boolean): boolean =>
    serverAuthoritative ? availableProviders.includes(provider) : legacyEnabled
  const authorizeUrl = (provider: OAuthProvider): string => getAuthorizeUrl(provider, serverAuthoritative)

  return [
    {
      id: 'github',
      label: 'GitHub',
      enabled: isAvailable('github', githubEnabled),
      authorizeUrl: authorizeUrl('github'),
      status: isAvailable('github', githubEnabled) ? 'ready' : 'planned',
    },
    {
      id: 'google',
      label: 'Google',
      enabled: isAvailable('google', googleEnabled),
      authorizeUrl: authorizeUrl('google'),
      status: isAvailable('google', googleEnabled) ? 'ready' : 'planned',
    },
    {
      id: 'apple',
      label: 'Apple',
      enabled: isAvailable('apple', appleEnabled),
      authorizeUrl: authorizeUrl('apple'),
      status: isAvailable('apple', appleEnabled) ? 'ready' : 'planned',
    },
    {
      id: 'wechat',
      label: '微信',
      enabled: isAvailable('wechat', wechatEnabled),
      authorizeUrl: authorizeUrl('wechat'),
      status: isAvailable('wechat', wechatEnabled) ? 'ready' : 'planned',
    },
  ]
}

export function getOAuthProviderConfig(
  provider: OAuthProvider,
  availableProviders?: readonly OAuthProvider[],
): OAuthProviderConfig | undefined {
  return getOAuthProviderConfigs(availableProviders).find((item) => item.id === provider)
}

function appendBrowserProof(url: string, challenge: string): string {
  const target = new URL(url, window.location.href)
  target.searchParams.set('code_challenge', challenge)
  target.searchParams.set('code_challenge_method', 'S256')
  return target.toString()
}

function cancelledResult(): OAuthAuthorizeResult {
  return { ok: false, cancelled: true, message: '第三方登录请求已取消' }
}

export async function startOAuthAuthorize(
  provider: OAuthProvider,
  redirectPath: string,
  isCurrent: () => boolean = () => true,
  availableProviders?: readonly OAuthProvider[],
): Promise<OAuthAuthorizeResult> {
  const config = getOAuthProviderConfig(provider, availableProviders)
  if (!config) {
    return { ok: false, message: '未找到对应的第三方登录配置' }
  }

  if (!config.enabled) {
    return { ok: false, message: `${config.label} 登录准备中` }
  }

  if (!config.authorizeUrl) {
    return { ok: false, message: `${config.label} 登录未配置授权地址` }
  }

  let proof
  try {
    proof = await createOAuthBrowserProof(provider)
  } catch (_) {
    return { ok: false, message: `${config.label} 登录校验准备失败，请重试` }
  }

  if (!isCurrent()) return cancelledResult()
  if (!storeOAuthBrowserProof(proof)) {
    return { ok: false, message: `${config.label} 登录校验无法保存，请重试` }
  }
  if (!isCurrent()) {
    clearOAuthBrowserProof(proof)
    return cancelledResult()
  }

  setPendingAuthRedirect(redirectPath)
  if (!isCurrent()) {
    clearOAuthBrowserProof(proof)
    return cancelledResult()
  }

  window.location.assign(appendBrowserProof(config.authorizeUrl, proof.challenge))
  return { ok: true, message: `正在跳转到 ${config.label} 授权页` }
}
