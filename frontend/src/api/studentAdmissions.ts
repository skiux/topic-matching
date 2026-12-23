import http from './http'
import type { components } from './schema'

export type StudentAdmission = components['schemas']['StudentAdmissionResponse']

export async function listStudentAdmissions(batchId: number): Promise<StudentAdmission[]> {
  const { data } = await http.get<StudentAdmission[]>('/student/admissions', {
    params: { batchId },
  })
  return data
}

export async function confirmAdmission(id: number, onConflict: () => Promise<void>): Promise<void> {
  await http.post(`/student/admissions/${id}/confirm`, null, { onConflict })
}

export async function declineAdmission(id: number, onConflict: () => Promise<void>): Promise<void> {
  await http.post(`/student/admissions/${id}/decline`, null, { onConflict })
}
