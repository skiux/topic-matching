import type { Role } from './auth'
import http from './http'
import type { components } from './schema'

export type User = components['schemas']['UserResponse']
export type UserPage = components['schemas']['PageResultUserResponse']
export type NewPassword = components['schemas']['NewPasswordResponse']

export interface UserFilter {
  username?: string
  role?: Role
}

/** @param page counted from 1 */
export async function listUsers(filter: UserFilter, page: number, size: number): Promise<UserPage> {
  const { data } = await http.get<UserPage>('/admin/users', { params: { ...filter, page, size } })
  return data
}

export async function createAdmin(username: string): Promise<NewPassword> {
  const { data } = await http.post<NewPassword>('/admin/users', { username })
  return data
}

export async function resetPassword(id: number): Promise<NewPassword> {
  const { data } = await http.post<NewPassword>(`/admin/users/${id}/reset-password`)
  return data
}

export async function disableUser(id: number, onConflict: () => Promise<void>): Promise<void> {
  await http.post(`/admin/users/${id}/disable`, null, { onConflict })
}
