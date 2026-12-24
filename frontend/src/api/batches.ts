import http from './http'
import type { components } from './schema'

export type AdvancePreview = components['schemas']['AdvancePreviewResponse']
export type AdvanceRequest = components['schemas']['AdvanceRequest']
export type Batch = components['schemas']['BatchResponse']
export type BatchDetails = components['schemas']['BatchDetailsResponse']
export type ExtendStageRequest = components['schemas']['ExtendStageRequest']
export type CreateBatchRequest = components['schemas']['CreateBatchRequest']
export type Round = components['schemas']['RoundResponse']
export type RoundSettings = components['schemas']['RoundSettings']
export type StageRef = components['schemas']['StageRef']
export type StageWindow = components['schemas']['StageWindow']
/** Without `stages` the server keeps the time windows or generates them again (api.md, section 2.5) */
export type UpdateRoundsRequest = components['schemas']['UpdateRoundsRequest']

export async function listBatches(): Promise<Batch[]> {
  const { data } = await http.get<Batch[]>('/batches')
  return data
}

export async function fetchBatch(id: number): Promise<BatchDetails> {
  const { data } = await http.get<BatchDetails>(`/admin/batches/${id}`)
  return data
}

export async function createBatch(request: CreateBatchRequest): Promise<BatchDetails> {
  const { data } = await http.post<BatchDetails>('/admin/batches', request)
  return data
}

export async function updateRounds(
  id: number,
  request: UpdateRoundsRequest,
  onConflict: () => Promise<void>,
): Promise<BatchDetails> {
  const { data } = await http.put<BatchDetails>(`/admin/batches/${id}/rounds`, request, {
    onConflict,
  })
  return data
}

export async function startBatch(
  id: number,
  onConflict: () => Promise<void>,
): Promise<BatchDetails> {
  const { data } = await http.post<BatchDetails>(`/admin/batches/${id}/start`, null, { onConflict })
  return data
}

export async function extendStage(
  id: number,
  request: ExtendStageRequest,
  onConflict: () => void,
): Promise<BatchDetails> {
  const { data } = await http.post<BatchDetails>(`/admin/batches/${id}/extend-stage`, request, {
    onConflict,
  })
  return data
}

/** @param roundId the round that begins or goes on */
export async function fetchAdvancePreview(roundId: number): Promise<AdvancePreview> {
  const { data } = await http.get<AdvancePreview>(`/admin/rounds/${roundId}/advance-preview`)
  return data
}

export async function advanceRound(
  roundId: number,
  request: AdvanceRequest,
  onConflict: () => void,
): Promise<BatchDetails> {
  const { data } = await http.post<BatchDetails>(`/admin/rounds/${roundId}/advance`, request, {
    onConflict,
  })
  return data
}

/** Refused if an admission has changed since the final results were published */
export async function closeBatch(
  id: number,
  onConflict: () => Promise<void>,
): Promise<BatchDetails> {
  const { data } = await http.post<BatchDetails>(`/admin/batches/${id}/close`, null, { onConflict })
  return data
}
