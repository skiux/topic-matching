import http from './http'
import type { components } from './schema'

export type TopicSummary = components['schemas']['TopicSummaryResponse']
export type TopicPage = components['schemas']['PageResultTopicSummaryResponse']
export type AdminTopic = components['schemas']['AdminTopicResponse']
export type ReviewStatus = TopicSummary['reviewStatus']
export type ReviewRequest = components['schemas']['ReviewRequest']

export interface TopicFilter {
  batchId: number
  /** Without it, the topics that have been withdrawn are left out */
  status?: ReviewStatus
  keyword?: string
}

/** @param page counted from 1 */
export async function listTopics(
  filter: TopicFilter,
  page: number,
  size: number,
): Promise<TopicPage> {
  const { data } = await http.get<TopicPage>('/admin/topics', { params: { ...filter, page, size } })
  return data
}

export async function fetchTopic(id: number): Promise<AdminTopic> {
  const { data } = await http.get<AdminTopic>(`/admin/topics/${id}`)
  return data
}

export async function reviewTopic(
  id: number,
  request: ReviewRequest,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`/admin/topics/${id}/review`, request, { onConflict })
}

export async function withdrawTopic(id: number, onConflict: () => Promise<void>): Promise<void> {
  await http.post(`/admin/topics/${id}/withdraw`, null, { onConflict })
}
