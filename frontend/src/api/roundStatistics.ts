import http from './http'
import type { components } from './schema'

export type RoundStatistics = components['schemas']['RoundStatisticsResponse']
export type TopicStatistics = components['schemas']['TopicStatisticsResponse']

/**
 * @param keyword a part of the title or of the teacher's name; undefined for all topics
 * @param page counted from 1
 */
export async function fetchRoundStatistics(
  roundId: number,
  keyword: string | undefined,
  page: number,
  size: number,
): Promise<RoundStatistics> {
  const { data } = await http.get<RoundStatistics>(`/admin/rounds/${roundId}/statistics`, {
    params: { keyword, page, size },
  })
  return data
}
