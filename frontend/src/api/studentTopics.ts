import http from './http'
import type { components } from './schema'

export type StudentTopics = components['schemas']['StudentTopicsResponse']
export type CurrentRound = components['schemas']['CurrentRoundResponse']
export type StudentTopic = components['schemas']['StudentTopicResponse']
export type StudentTopicDetails = components['schemas']['StudentTopicDetailResponse']

export interface StudentTopicFilter {
  batchId: number
  /** A part of the title or of the teacher's name */
  keyword?: string
  availableOnly?: boolean
}

/** @param page counted from 1 */
export async function listStudentTopics(
  filter: StudentTopicFilter,
  page: number,
  size: number,
): Promise<StudentTopics> {
  const { data } = await http.get<StudentTopics>('/student/topics', {
    params: { ...filter, page, size },
  })
  return data
}

export async function fetchStudentTopic(id: number): Promise<StudentTopicDetails> {
  const { data } = await http.get<StudentTopicDetails>(`/student/topics/${id}`)
  return data
}
