import api from './client'

export type AccountExportProof =
  | { currentPassword: string; emailCode?: never }
  | { emailCode: string; currentPassword?: never }

export type AccountClosureProof =
  | { confirmation: '注销账号'; currentPassword: string; emailCode?: never }
  | { confirmation: '注销账号'; emailCode: string; currentPassword?: never }

const AUTHENTICATION_ERROR = '登录状态已失效，请刷新页面后重试'

function requireToken(authToken: string): string {
  const token = authToken.trim()
  if (!token) throw new Error(AUTHENTICATION_ERROR)
  return token
}

function authHeaders(authToken: string): { Authorization: string } {
  return { Authorization: `Bearer ${requireToken(authToken)}` }
}

function rawJsonConfig(authToken: string) {
  return {
    headers: authHeaders(authToken),
    responseType: 'text' as const,
    // Keep the response as text. Parsing and re-stringifying here would round
    // long JSON integer IDs before the browser gets a chance to save them.
    transformResponse: [(value: unknown) => value],
  }
}

function requireRawJson(value: unknown, context: string): string {
  if (typeof value !== 'string' || !value.trim()) {
    throw new Error(`${context}响应格式错误，请稍后重试`)
  }
  return value
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

/**
 * Read the email contact without relying on the automatic client credential.
 * The export page needs the verified flag, not only the cached profile email.
 */
export async function getVerifiedAccountEmail(authToken: string): Promise<string | null> {
  const response = await api.get('/users/me/security/contacts', {
    headers: authHeaders(authToken),
  })
  const data: unknown = response.data
  if (!isRecord(data)
    || typeof data.emailVerified !== 'boolean'
    || (data.email !== null && typeof data.email !== 'string')) {
    throw new Error('安全联系方式响应格式错误，请稍后重试')
  }
  if (!data.emailVerified || typeof data.email !== 'string' || !data.email.trim()) return null
  return data.email.trim()
}

export async function requestAccountExportEmailCode(authToken: string): Promise<void> {
  const response = await api.post('/users/me/data-export/email-code', undefined, {
    headers: authHeaders(authToken),
  })
  if (response.status !== 202) {
    throw new Error('账户导出验证码请求响应格式错误，请稍后重试')
  }
}

export async function submitAccountExport(
  authToken: string,
  proof: AccountExportProof,
): Promise<string> {
  const payload = 'currentPassword' in proof
    ? { currentPassword: proof.currentPassword }
    : { emailCode: proof.emailCode }
  const response = await api.post('/users/me/data-export', payload, rawJsonConfig(authToken))
  if (response.status !== 200) {
    throw new Error('账号数据服务导出响应格式错误，请稍后重试')
  }
  return requireRawJson(response.data, '账号数据服务导出')
}

export async function getChatAccountExport(authToken: string): Promise<string> {
  const response = await api.get('/chat/account-export', rawJsonConfig(authToken))
  if (response.status !== 200) {
    throw new Error('聊天服务账户导出响应格式错误，请稍后重试')
  }
  return requireRawJson(response.data, '聊天服务账户导出')
}

export async function getNotificationsAccountExport(authToken: string): Promise<string> {
  const response = await api.get('/notifications/account-export', rawJsonConfig(authToken))
  if (response.status !== 200) {
    throw new Error('通知服务账户导出响应格式错误，请稍后重试')
  }
  return requireRawJson(response.data, '通知服务账户导出')
}

export async function requestAccountClosureEmailCode(authToken: string): Promise<void> {
  const response = await api.post('/users/me/account-closure/email-code', undefined, {
    headers: authHeaders(authToken),
  })
  if (response.status !== 202) {
    throw new Error('账号注销验证码请求响应格式错误，请稍后重试')
  }
}

export async function submitAccountClosure(
  authToken: string,
  proof: AccountClosureProof,
): Promise<void> {
  const payload = 'currentPassword' in proof
    ? { confirmation: '注销账号' as const, currentPassword: proof.currentPassword }
    : { confirmation: '注销账号' as const, emailCode: proof.emailCode }
  const response = await api.post('/users/me/account-closure', payload, {
    headers: authHeaders(authToken),
  })
  if (response.status !== 202) {
    throw new Error('账号注销结果未确认，请稍后重试')
  }
}
