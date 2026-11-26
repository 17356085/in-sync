export type SecurityContactChannel = 'email' | 'phone'

export type SecuritySessionStatus = 'active' | 'revoked' | 'expired'

export interface SecuritySession {
  id: string
  device: string
  createdAt: string
  expiresAt: string
  current: boolean
  status: SecuritySessionStatus
}

export interface SecuritySessionsResponse {
  currentTracked: boolean
  sessions: SecuritySession[]
}

export interface SecurityContacts {
  email: string | null
  emailVerified: boolean
  phone: string | null
  phoneVerified: boolean
}
