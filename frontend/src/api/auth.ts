import { isAxiosError } from 'axios'
import http from './http'
import type { components } from './schema'

export type CurrentUser = components['schemas']['CurrentUserResponse']
export type Role = CurrentUser['role']

/** For requests to which 401 is a normal answer rather than the sign of an expired session */
const accept401 = { validateStatus: (status: number) => status === 200 || status === 401 }

/** Returns null if nobody is logged in. The response brings the XSRF-TOKEN cookie (ADR 0002). */
export async function fetchCurrentUser(): Promise<CurrentUser | null> {
  const { status, data } = await http.get('/auth/me', accept401)
  return status === 200 ? data : null
}

/** Returns null if the username or password is wrong */
export async function login(username: string, password: string): Promise<CurrentUser | null> {
  const form = new URLSearchParams({ username, password })
  const { status, data } = await retryWithNewToken(() => http.post('/auth/login', form, accept401))
  return status === 200 ? data : null
}

export async function logout(): Promise<void> {
  await retryWithNewToken(() => http.post('/auth/logout'))
}

/**
 * Login and logout are open to everyone, so a 403 can only mean that the CSRF token is missing or
 * out of date. The request is then repeated once with a new token.
 */
async function retryWithNewToken<T>(request: () => Promise<T>): Promise<T> {
  try {
    return await request()
  } catch (error) {
    if (!isAxiosError(error) || error.response?.status !== 403) throw error
    await fetchCurrentUser()
    return request()
  }
}
