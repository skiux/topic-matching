import http from './http'
import type { components } from './schema'

export type StudentProfile = components['schemas']['StudentProfileResponse']
export type TeacherProfile = components['schemas']['TeacherProfileResponse']
export type UpdateTeacherProfileRequest = components['schemas']['UpdateTeacherProfileRequest']

export async function fetchStudentProfile(): Promise<StudentProfile> {
  const { data } = await http.get<StudentProfile>('/student/profile')
  return data
}

/** @param profile introduction and skills; null for none */
export async function updateStudentProfile(profile: string | null): Promise<StudentProfile> {
  const { data } = await http.put<StudentProfile>('/student/profile', { profile })
  return data
}

export async function fetchTeacherProfile(): Promise<TeacherProfile> {
  const { data } = await http.get<TeacherProfile>('/teacher/profile')
  return data
}

export async function updateTeacherProfile(
  request: UpdateTeacherProfileRequest,
): Promise<TeacherProfile> {
  const { data } = await http.put<TeacherProfile>('/teacher/profile', request)
  return data
}
