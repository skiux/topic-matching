import http from './http'
import type { components } from './schema'

export type TeacherApplications = components['schemas']['TeacherApplicationsResponse']
export type TeacherApplication = components['schemas']['TeacherApplicationResponse']
export type TeacherAdmission = components['schemas']['TeacherAdmissionResponse']

export interface TeacherApplicationFilter {
  batchId: number
  topicId?: number
  /** Only what can be decided on in the present stage */
  decidableOnly?: boolean
}

/** @param page counted from 1 */
export async function listTeacherApplications(
  filter: TeacherApplicationFilter,
  page: number,
  size: number,
): Promise<TeacherApplications> {
  const { data } = await http.get<TeacherApplications>('/teacher/applications', {
    params: { ...filter, page, size },
  })
  return data
}

export async function admitApplication(id: number, onConflict: () => Promise<void>): Promise<void> {
  await http.post(`/teacher/applications/${id}/admit`, null, { onConflict })
}

/** @param reason shown to the student; null for none */
export async function returnApplication(
  id: number,
  reason: string | null,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`/teacher/applications/${id}/return`, { reason }, { onConflict })
}

export async function listTeacherAdmissions(batchId: number): Promise<TeacherAdmission[]> {
  const { data } = await http.get<TeacherAdmission[]>('/teacher/admissions', {
    params: { batchId },
  })
  return data
}
