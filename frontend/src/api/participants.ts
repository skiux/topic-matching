import http, { fileForm } from './http'
import type { components } from './schema'

export type Participant = components['schemas']['ParticipantResponse']
export type ParticipantPage = components['schemas']['PageResultParticipantResponse']
export type ParticipantsImported = components['schemas']['ParticipantImportResponse']
export type AddParticipantRequest = components['schemas']['AddParticipantRequest']
export type CorrectMajorRequest = components['schemas']['CorrectMajorRequest']

export interface ParticipantFilter {
  keyword?: string
  majorId?: number
  matchStatus?: Participant['matchStatus']
}

const path = (batchId: number) => `/admin/batches/${batchId}/participants`

/** @param page counted from 1 */
export async function listParticipants(
  batchId: number,
  filter: ParticipantFilter,
  page: number,
  size: number,
): Promise<ParticipantPage> {
  const params = { ...filter, page, size }
  const { data } = await http.get<ParticipantPage>(path(batchId), { params })
  return data
}

export async function importParticipants(
  batchId: number,
  file: File,
  onConflict: () => Promise<void>,
): Promise<ParticipantsImported> {
  const url = `${path(batchId)}/import`
  const { data } = await http.post<ParticipantsImported>(url, fileForm(file), { onConflict })
  return data
}

/** Resolves to false if the same administrator has added the student before, so that nothing has changed */
export async function addParticipant(
  batchId: number,
  request: AddParticipantRequest,
  onConflict: () => Promise<void>,
): Promise<boolean> {
  const { status } = await http.post(path(batchId), request, { onConflict })
  return status === 201
}

export async function removeParticipant(
  batchId: number,
  studentId: number,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.delete(`${path(batchId)}/${studentId}`, { onConflict })
}

/** The student does not take part any more; what the student has submitted is cancelled */
export async function excludeParticipant(
  batchId: number,
  studentId: number,
  reason: string,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`${path(batchId)}/${studentId}/exclude`, { reason }, { onConflict })
}

/** An excluded student takes part again */
export async function readmitParticipant(
  batchId: number,
  studentId: number,
  reason: string,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`${path(batchId)}/${studentId}/readmit`, { reason }, { onConflict })
}

/** Only the major that counts for the batch */
export async function correctParticipantMajor(
  batchId: number,
  studentId: number,
  request: CorrectMajorRequest,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`${path(batchId)}/${studentId}/correct-major`, request, { onConflict })
}

/** Only the major of the person; the batches keep theirs */
export async function correctStudentMajor(
  studentId: number,
  request: CorrectMajorRequest,
): Promise<void> {
  await http.post(`/admin/students/${studentId}/correct-major`, request)
}
