import http from './http'
import type { components } from './schema'

export type AllocationOverview = components['schemas']['AllocationOverviewResponse']
export type AllocationRun = components['schemas']['AllocationRunResponse']
export type AllocationDetail = components['schemas']['AllocationDetailResponse']
export type AllocationDetailPage = components['schemas']['PageResultAllocationDetailResponse']
export type AllocationExport = components['schemas']['AllocationExportResponse']
export type AllocationVerification = components['schemas']['AllocationVerificationResponse']

export interface AllocationDetailFilter {
  matchType?: AllocationDetail['matchType']
  keyword?: string
}

/** What is checked before the round is frozen, and what has been done so far, the latest run first */
export async function fetchAllocation(roundId: number): Promise<AllocationOverview> {
  const { data } = await http.get<AllocationOverview>(`/admin/rounds/${roundId}/allocation`)
  return data
}

/** @param confirmationReason why to go on in spite of too few places; null if there are enough */
export async function freezeAllocation(
  roundId: number,
  confirmationReason: string | null,
  onConflict: () => Promise<void>,
): Promise<void> {
  const url = `/admin/rounds/${roundId}/allocation/freeze`
  await http.post(url, { confirmationReason }, { onConflict })
}

/** @param runId the plan on the page; the server refuses if it is not the present one any more */
export async function commitAllocation(
  roundId: number,
  runId: number,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`/admin/rounds/${roundId}/allocation/commit`, { runId }, { onConflict })
}

export async function voidAllocationRun(
  runId: number,
  reason: string,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`/admin/allocation-runs/${runId}/void`, { reason }, { onConflict })
}

/** @param page counted from 1 */
export async function listAllocationDetails(
  runId: number,
  filter: AllocationDetailFilter,
  page: number,
  size: number,
): Promise<AllocationDetailPage> {
  const { data } = await http.get<AllocationDetailPage>(`/admin/allocation-runs/${runId}/details`, {
    params: { ...filter, page, size },
  })
  return data
}

/** Lets the server calculate the run again */
export async function verifyAllocationRun(runId: number): Promise<AllocationVerification> {
  const { data } = await http.get<AllocationVerification>(
    `/admin/allocation-runs/${runId}/verification`,
  )
  return data
}

/** What scripts/allocation_reference.py needs to calculate the run again */
export async function exportAllocationRun(runId: number): Promise<AllocationExport> {
  const { data } = await http.get<AllocationExport>(`/admin/allocation-runs/${runId}/export`)
  return data
}
