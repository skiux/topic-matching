import http from './http'

export interface Batch {
  id: number
  name: string
  /** ISO 8601 instant, for example 2026-12-20T01:00:00Z */
  createdAt: string
}

export async function listBatches(): Promise<Batch[]> {
  const { data } = await http.get('/batches')
  return data
}
