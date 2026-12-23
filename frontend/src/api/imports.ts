import http, { fileForm } from './http'
import type { components } from './schema'

export type PeopleImported = components['schemas']['ImportResponse']
export type NewAccount = components['schemas']['NewAccountResponse']

/** The passwords of the new accounts are only in this answer */
export async function importPeople(
  kind: 'students' | 'teachers',
  file: File,
): Promise<PeopleImported> {
  const { data } = await http.post<PeopleImported>(`/admin/imports/${kind}`, fileForm(file))
  return data
}
