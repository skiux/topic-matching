import type { components } from '@/api/schema'
import { formatTime } from '@/utils/time'

type Schemas = components['schemas']
type ReasonCode = NonNullable<Schemas['StudentApplicationResponse']['reasonCode']>
type Admission = Pick<Schemas['StudentAdmissionResponse'], 'source' | 'roundNo'>

/** The names of the reason codes (SRS 6.3) */
export const REASONS: Record<ReasonCode, string> = {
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
