import api from './client'
import type {
  SecurityContactChannel,
  SecurityContacts,
  SecuritySession,
  SecuritySessionStatus,
  SecuritySessionsResponse,
} from '@/types'

const SESSION_STATUSES: ReadonlySet<SecuritySessionStatus> = new Set(['active', 'revoked', 'expired'])

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function requiredString(value: unknown, field: string, context: string): string {
  if (typeof value !== 'string' || !value.trim()) {
    throw new Error(`${context}响应中的 ${field} 格式错误`)
  }
  return value.trim()
}

function nullableString(value: unknown, field: string, context: string): string | null {
  if (value === null) return null
  if (typeof value !== 'string') {
    throw new Error(`${context}响应中的 ${field} 格式错误`)
  }
  const normalized = value.trim()
  return normalized || null
}

function parseContacts(value: unknown): SecurityContacts {
  const context = '账号安全联系方式'
  if (!isRecord(value)
    || !Object.prototype.hasOwnProperty.call(value, 'email')
    || !Object.prototype.hasOwnProperty.call(value, 'emailVerified')
    || !Object.prototype.hasOwnProperty.call(value, 'phone')
    || !Object.prototype.hasOwnProperty.call(value, 'phoneVerified')) {
    throw new Error(`${context}响应无效，请重试`)
  }
  if (typeof value.emailVerified !== 'boolean' || typeof value.phoneVerified !== 'boolean') {
    throw new Error(`${context}响应中的 verified 格式错误`)
  }
  return {
    email: nullableString(value.email, 'email', context),
    emailVerified: value.emailVerified,
    phone: nullableString(value.phone, 'phone', context),
    phoneVerified: value.phoneVerified,
  }
}

function parseSession(value: unknown): SecuritySession {
  const context = '登录会话'
  if (!isRecord(value)
    || !Object.prototype.hasOwnProperty.call(value, 'id')
    || !Object.prototype.hasOwnProperty.call(value, 'device')
    || !Object.prototype.hasOwnProperty.call(value, 'createdAt')
    || !Object.prototype.hasOwnProperty.call(value, 'expiresAt')
    || !Object.prototype.hasOwnProperty.call(value, 'current')
    || !Object.prototype.hasOwnProperty.call(value, 'status')) {
    throw new Error(`${context}响应无效，请重试`)
  }

  const id = typeof value.id === 'number' && Number.isSafeInteger(value.id) && value.id > 0
    ? String(value.id)
    : requiredString(value.id, 'id', context)
  const status = value.status
  if (typeof status !== 'string' || !SESSION_STATUSES.has(status as SecuritySessionStatus)) {
    throw new Error(`${context}响应中的 status 格式错误`)
  }
  if (typeof value.current !== 'boolean') {
    throw new Error(`${context}响应中的 current 格式错误`)
  }

  return {
    id,
    device: requiredString(value.device, 'device', context),
    createdAt: requiredString(value.createdAt, 'createdAt', context),
    expiresAt: requiredString(value.expiresAt, 'expiresAt', context),
    current: value.current,
    status: status as SecuritySessionStatus,
  }
}

function parseSessions(value: unknown): SecuritySessionsResponse {
  const context = '登录会话列表'
  if (!isRecord(value)
    || typeof value.currentTracked !== 'boolean'
    || !Array.isArray(value.sessions)) {
    throw new Error(`${context}响应无效，请重试`)
  }
  return {
    currentTracked: value.currentTracked,
    sessions: value.sessions.map(parseSession),
  }
}

export async function getSecurityContacts(): Promise<SecurityContacts> {
  const { data } = await api.get('/users/me/security/contacts')
  return parseContacts(data)
}

export type SecurityContactProof =
  | { currentPassword: string; emailCode?: never; phoneCode?: never }
  | { emailCode: string; currentPassword?: never; phoneCode?: never }
  | { phoneCode: string; currentPassword?: never; emailCode?: never }

export async function requestSecurityContactIdentityCode(
  target: SecurityContactChannel,
  channel: SecurityContactChannel,
): Promise<void> {
  const response = await api.post(`/users/me/security/contacts/${target}/identity-code`, { channel })
  if (response.status !== 202) {
    throw new Error('身份验证码请求响应格式错误')
  }
}

export async function requestSecurityContact(
  channel: SecurityContactChannel,
  value: string,
  proof: SecurityContactProof,
): Promise<void> {
  const response = await api.post(`/users/me/security/contacts/${channel}/request`, {
    value: value.trim(),
    ...proof,
  })
  if (response.status !== 202) {
    throw new Error('联系方式验证码请求响应格式错误')
  }
}

export async function confirmSecurityContact(
  channel: SecurityContactChannel,
  value: string,
  code: string,
): Promise<void> {
  const response = await api.post(`/users/me/security/contacts/${channel}/confirm`, {
    value: value.trim(),
    code: code.trim(),
  })
  if (response.status !== 204) {
    throw new Error('联系方式验证结果未确认，请稍后重试')
  }
}

export async function getSecuritySessions(): Promise<SecuritySessionsResponse> {
  const { data } = await api.get('/users/me/security/sessions')
  return parseSessions(data)
}

export async function revokeSecuritySession(id: string): Promise<void> {
  const normalized = id.trim()
  if (!normalized) throw new Error('登录会话标识无效')
  const response = await api.delete(`/users/me/security/sessions/${encodeURIComponent(normalized)}`)
  if (response.status !== 204) {
    throw new Error('登录会话撤销结果未确认，请稍后重试')
  }
}

export async function revokeCurrentSecuritySession(): Promise<void> {
  const response = await api.delete('/users/me/security/sessions/current')
  if (response.status !== 204) {
    throw new Error('当前登录会话撤销结果未确认，请稍后重试')
  }
}

/**
 * Best-effort propagation used by the ordinary logout action. Native fetch is
 * deliberate here: this request is bound to the token captured before local
 * logout and must not let the Axios 401 interceptor clear a newer session.
 */
export async function propagateCurrentSecuritySessionRevocation(authToken: string): Promise<void> {
  const token = authToken.trim()
  if (!token) return
  const baseUrl = import.meta.env.VITE_API_BASE_URL || '/api/v1'
  await fetch(`${baseUrl}/users/me/security/sessions/current`, {
    method: 'DELETE',
    headers: { Authorization: `Bearer ${token}` },
  })
}
