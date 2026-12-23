import type { components } from '@/api/schema'
import { formatTime } from '@/utils/time'

type Schemas = components['schemas']
type Application = Pick<Schemas['StudentApplicationResponse'], 'status' | 'reasonCode'>
type Admission = Pick<Schemas['StudentAdmissionResponse'], 'source' | 'roundNo'>

// The names of SRS 6.1, 6.3 and 6.4, for teachers and students

const APPLICATION_STATUS_NAMES: Record<Application['status'], string> = {
  SUBMITTED: '已提交',
  WITHDRAWN: '已撤回',
  RETURNED: '已退回',
  ADMITTED: '已录取，待确认',
  CONFIRMED: '已确认',
  CANCELLED: '已撤销',
}

export const REASONS: Record<NonNullable<Application['reasonCode']>, string> = {
  TEACHER: '教师退回',
  PHASE_TIMEOUT: '教师未在本段处理',
  STUDENT_DECLINED: '学生拒绝录取',
  CONFIRM_TIMEOUT: '逾期未确认',
  STUDENT_ADMITTED: '学生的其他志愿已被录取',
  TOPIC_WITHDRAWN: '题目已撤下',
  ADMIN_REVOKED: '管理员解除录取',
  ALLOCATION_CLOSED: '调剂中未命中',
  STUDENT_EXCLUDED: '学生已退出本批次',
}

/** With the code, for administrators */
export function applicationStatusText(status: Application['status']): string {
  return `${APPLICATION_STATUS_NAMES[status]}（${status}）`
}

export function admissionStatusText(status: Schemas['StudentAdmissionResponse']['status']): string {
  return `${ADMISSION_STATUS_NAMES[status]}（${status}）`
}

/** For example 已退回（教师未在本段处理） */
export function applicationStatus({ status, reasonCode }: Application): string {
  return `${APPLICATION_STATUS_NAMES[status]}${reasonCode ? `（${REASONS[reasonCode]}）` : ''}`
}

export const ADMISSION_STATUS_NAMES: Record<Schemas['StudentAdmissionResponse']['status'], string> =
  {
    PENDING: '待确认',
    EFFECTIVE: '已生效',
    CANCELLED: '已取消',
    REVOKED: '已解除',
  }

/** Where an admission comes from, as it is published */
export function sourceName({ source, roundNo }: Admission): string {
  switch (source) {
    case 'DUAL_SELECTION':
      return `第 ${roundNo} 轮双选`
    case 'MANUAL':
      return '人工'
    case 'PRE_ASSIGNED':
      return '人工（预分配）'
    default:
      return '调剂'
  }
}

/** Until when a student can answer a pending admission, or why not at present; it always has both times */
export function answerPeriod({
  unavailableReason,
  confirmStartAt,
  confirmEndAt,
}: Schemas['StudentAdmissionResponse']): string {
  const end = formatTime(confirmEndAt!)
  switch (unavailableReason) {
    case null:
      return `请在 ${end}（北京时间）前确认，逾期未确认的录取会被取消`
    case 'STAGE_CLOSED':
      return `确认阶段开始后才能确认，计划 ${formatTime(confirmStartAt!)} 至 ${end}（北京时间）`
    default:
      return '确认时间已过，等待管理员结算'
  }
}
