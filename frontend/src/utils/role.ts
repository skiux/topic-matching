import type { Role } from '@/api/auth'

export const ROLE_NAMES: Record<Role, string> = {
  ADMIN: '管理员',
  TEACHER: '教师',
  STUDENT: '学生',
}
