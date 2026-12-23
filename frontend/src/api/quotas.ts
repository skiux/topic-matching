import http from './http'
import type { components } from './schema'

export type QuotaStatistics = components['schemas']['QuotaStatisticsResponse']
export type TeacherQuota = components['schemas']['TeacherQuotaResponse']
export type TeacherQuotaPage = components['schemas']['PageResultTeacherQuotaResponse']
export type TeacherCapacity = components['schemas']['TeacherCapacity']
export type TopicQuotas = components['schemas']['TopicQuotasResponse']
export type MajorQuota = components['schemas']['MajorQuotaResponse']
export type RoundLimit = components['schemas']['RoundLimitResponse']
export type UpdateMajorQuotasRequest = components['schemas']['UpdateMajorQuotasRequest']

export async function fetchQuotaStatistics(batchId: number): Promise<QuotaStatistics> {
  const { data } = await http.get<QuotaStatistics>(`/admin/batches/${batchId}/quota-statistics`)
  return data
}

/** @param page counted from 1 */
export async function listTeacherQuotas(
  batchId: number,
  keyword: string | undefined,
  page: number,
  size: number,
): Promise<TeacherQuotaPage> {
  const { data } = await http.get<TeacherQuotaPage>(`/admin/batches/${batchId}/teacher-quotas`, {
    params: { keyword, page, size },
  })
  return data
}

/** Saves all of them or none */
export async function updateTeacherQuotas(
  batchId: number,
  quotas: TeacherCapacity[],
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.put(`/admin/batches/${batchId}/teacher-quotas`, { quotas }, { onConflict })
}

export async function fetchTopicQuotas(topicId: number): Promise<TopicQuotas> {
  const { data } = await http.get<TopicQuotas>(`/admin/topics/${topicId}/quotas`)
  return data
}

export async function updateTopicCapacity(
  topicId: number,
  capacity: number,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.put(`/admin/topics/${topicId}/capacity`, { capacity }, { onConflict })
}

/** Majors that are not listed keep their quota */
export async function updateMajorQuotas(
  topicId: number,
  request: UpdateMajorQuotasRequest,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.put(`/admin/topics/${topicId}/major-quotas`, request, { onConflict })
}

export async function updateApplicationLimit(
  roundId: number,
  topicId: number,
  applicationLimit: number,
  onConflict: () => Promise<void>,
): Promise<void> {
  const limits = [{ topicId, applicationLimit }]
  await http.put(`/admin/rounds/${roundId}/topic-limits`, { limits }, { onConflict })
}
