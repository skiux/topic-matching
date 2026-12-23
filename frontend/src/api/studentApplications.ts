import http from './http'
import type { components } from './schema'

export type StudentApplication = components['schemas']['StudentApplicationResponse']
export type StudentApplications = components['schemas']['StudentApplicationsResponse']
export type SubmitRequest = components['schemas']['SubmitRequest']

export async function fetchStudentApplications(batchId: number): Promise<StudentApplications> {
  const { data } = await http.get<StudentApplications>('/student/applications', {
    params: { batchId },
  })
  return data
}

export async function submitApplication(
  request: SubmitRequest,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post('/student/applications', request, { onConflict })
}

export async function withdrawApplication(
  id: number,
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.post(`/student/applications/${id}/withdraw`, null, { onConflict })
}

/** @param applicationIds all submitted applications of the round, the first choice first */
export async function updateApplicationOrder(
  roundId: number,
  applicationIds: number[],
  onConflict: () => Promise<void>,
): Promise<void> {
  await http.put(`/student/rounds/${roundId}/application-order`, { applicationIds }, { onConflict })
}
