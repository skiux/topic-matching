import http from './http'
import type { components } from './schema'

export type Publication = components['schemas']['PublicationResponse']
export type PublicationSummary = components['schemas']['PublicationSummaryResponse']

/** The latest first */
export async function listPublications(batchId: number): Promise<PublicationSummary[]> {
  const { data } = await http.get<PublicationSummary[]>('/publications', { params: { batchId } })
  return data
}

export async function fetchPublication(id: number): Promise<Publication> {
  const { data } = await http.get<Publication>(`/publications/${id}`)
  return data
}

/** Returns the latest publication of the round if the results have not changed since */
export async function publishRound(
  roundId: number,
  onConflict: () => Promise<void>,
): Promise<Publication> {
  const { data } = await http.post<Publication>(`/admin/rounds/${roundId}/publications`, null, {
    onConflict,
  })
  return data
}

/** Like publishRound, for the results of the whole batch */
export async function publishFinal(
  batchId: number,
  onConflict: () => Promise<void>,
): Promise<Publication> {
  const { data } = await http.post<Publication>(`/admin/batches/${batchId}/publications`, null, {
    onConflict,
  })
  return data
}

/** An .xlsx file */
export async function exportResults(batchId: number): Promise<Blob> {
  const { data } = await http.get<Blob>(`/admin/batches/${batchId}/results/export`, {
    responseType: 'blob',
  })
  return data
}
