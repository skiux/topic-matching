import http from './http'
import type { components } from './schema'

export type OperationLog = components['schemas']['OperationLogResponse']
export type OperationLogPage = components['schemas']['PageResultOperationLogResponse']

export interface OperationLogFilter {
  batchId: number
  /** The whole number */
  studentNo?: string
  topicId?: number
}

/**
 * In the order in which the changes were made.
 *
 * @param page counted from 1
 */
export async function listOperationLogs(
  filter: OperationLogFilter,
  page: number,
  size: number,
): Promise<OperationLogPage> {
  const params = { ...filter, page, size }
  const { data } = await http.get<OperationLogPage>('/admin/operation-logs', { params })
  return data
}
