import http from './http'
import type { components } from './schema'

export type Batch = components['schemas']['BatchResponse']

export async function listBatches(): Promise<Batch[]> {
  const { data } = await http.get<Batch[]>('/batches')
  return data
}
