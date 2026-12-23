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
