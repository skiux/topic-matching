import http from './http'
import type { components } from './schema'

export type Admission = components['schemas']['AdminAdmissionResponse']
export type AdmissionPage = components['schemas']['PageResultAdminAdmissionResponse']
export type AssignableTopic = components['schemas']['AssignableTopicResponse']
export type AssignableTopicPage = components['schemas']['PageResultAssignableTopicResponse']
export type AssignRequest = components['schemas']['AssignRequest']

export interface AdmissionFilter {
  source?: Admission['source']
  /** A part of the student's number or name, the title or the teacher's name */
  keyword?: string
}

/**
 * The pending and effective ones.
 *
 * @param page counted from 1
 */
export async function listAdmissions(
  batchId: number,
  filter: AdmissionFilter,
  page: number,
  size: number,
): Promise<AdmissionPage> {
  const params = { ...filter, page, size }
  const { data } = await http.get<AdmissionPage>(`/admin/batches/${batchId}/admissions`, { params })
  return data
}

/**
 * The topics that are open to the student's major, those with a place first.
 *
 * @param keyword a part of the title or of the teacher's name; undefined for all topics
 * @param page counted from 1
 */
export async function listAssignableTopics(
  batchId: number,
  studentId: number,
  keyword: string | undefined,
  page: number,
  size: number,
): Promise<AssignableTopicPage> {
  const { data } = await http.get<AssignableTopicPage>(
    `/admin/batches/${batchId}/participants/${studentId}/assignable-topics`,
    { params: { keyword, page, size } },
  )
  return data
}

export async function assignTopic(
  batchId: number,
  request: AssignRequest,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`/admin/batches/${batchId}/manual-assignments`, request, { onConflict })
}

export async function revokeAdmission(
  id: number,
  reason: string,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`/admin/admissions/${id}/revoke`, { reason }, { onConflict })
}
