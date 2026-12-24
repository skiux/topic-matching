import http from './http'
import type { components } from './schema'

export type AllocationResult = components['schemas']['StudentAllocationResultResponse']

/** Returns null before the allocation is committed and if the student has not taken part in it */
export async function fetchAllocationResult(batchId: number): Promise<AllocationResult | null> {
  const { status, data } = await http.get('/student/allocation-result', {
    params: { batchId },
    validateStatus: (code) => code === 200 || code === 404,
  })
  return status === 200 ? data : null
}
