import http from './http'
import type { components } from './schema'

export type Major = components['schemas']['MajorResponse']

export async function listMajors(): Promise<Major[]> {
  const { data } = await http.get<Major[]>('/admin/majors')
  return data
}

export async function createMajor(name: string): Promise<void> {
  await http.post('/admin/majors', { name })
}
