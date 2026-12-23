import http from './http'
import type { components } from './schema'

export type Major = components['schemas']['MajorResponse']
export type TeacherTopics = components['schemas']['TeacherTopicsResponse']
export type Topic = components['schemas']['TopicResponse']
export type TopicRequest = components['schemas']['TopicRequest']

export async function fetchTeacherTopics(batchId: number): Promise<TeacherTopics> {
  const { data } = await http.get<TeacherTopics>('/teacher/topics', { params: { batchId } })
  return data
}

export async function createTopic(
  batchId: number,
  request: TopicRequest,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post('/teacher/topics', request, { params: { batchId }, onConflict })
}

export async function updateTopic(
  id: number,
  request: TopicRequest,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.put(`/teacher/topics/${id}`, request, { onConflict })
}

export async function submitTopic(id: number, onConflict: () => Promise<void>): Promise<void> {
  await http.post(`/teacher/topics/${id}/submit`, null, { onConflict })
}

export async function withdrawTopic(id: number, onConflict: () => Promise<void>): Promise<void> {
  await http.post(`/teacher/topics/${id}/withdraw`, null, { onConflict })
}
