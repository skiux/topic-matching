import type { Batch } from '@/api/batches'
import type { Participant } from '@/api/participants'
import type { components } from '@/api/schema'
import type { ReviewStatus } from '@/api/topics'

type Schemas = components['schemas']

/** The name of a status (SRS 6) and its colour: warning if somebody has to act, info if it is over */
export interface Status {
  text: string
  tone: 'primary' | 'success' | 'warning' | 'danger' | 'info'
}

export const BATCH_STATUSES: Record<Batch['status'], Status> = {
  DRAFT: { text: '草稿', tone: 'info' },
  IN_PROGRESS: { text: '进行中', tone: 'primary' },
  CLOSED: { text: '已结束', tone: 'info' },
}

export const TOPIC_STATUSES: Record<ReviewStatus, Status> = {
  DRAFT: { text: '草稿', tone: 'info' },
  PENDING_REVIEW: { text: '待审核', tone: 'warning' },
  APPROVED: { text: '已通过', tone: 'success' },
  RETURNED: { text: '已退回', tone: 'danger' },
  WITHDRAWN: { text: '已撤下', tone: 'info' },
}

export const MATCH_STATUSES: Record<Participant['matchStatus'], Status> = {
  UNMATCHED: { text: '未匹配', tone: 'primary' },
  MATCHED: { text: '已匹配', tone: 'success' },
  ALLOCATING: { text: '调剂中', tone: 'primary' },
  MANUAL: { text: '兜底中', tone: 'warning' },
  EXCLUDED: { text: '已排除', tone: 'info' },
}

export const APPLICATION_STATUSES: Record<Schemas['StudentApplicationResponse']['status'], Status> =
  {
    SUBMITTED: { text: '已提交', tone: 'primary' },
    WITHDRAWN: { text: '已撤回', tone: 'info' },
    RETURNED: { text: '已退回', tone: 'danger' },
    ADMITTED: { text: '已录取，待确认', tone: 'warning' },
    CONFIRMED: { text: '已确认', tone: 'success' },
    CANCELLED: { text: '已撤销', tone: 'info' },
  }

export const ADMISSION_STATUSES: Record<Schemas['StudentAdmissionResponse']['status'], Status> = {
  PENDING: { text: '待确认', tone: 'warning' },
  EFFECTIVE: { text: '已生效', tone: 'success' },
  CANCELLED: { text: '已取消', tone: 'info' },
  REVOKED: { text: '已解除', tone: 'info' },
}

export const RUN_STATUSES: Record<Schemas['AllocationRunResponse']['status'], Status> = {
  PLANNED: { text: '待提交', tone: 'warning' },
  COMMITTED: { text: '已提交', tone: 'success' },
  VOIDED: { text: '已作废', tone: 'info' },
}

export const MATCH_TYPES: Record<Schemas['StudentAllocationResultResponse']['matchType'], Status> =
  {
    ALLOCATION_PREFERENCE: { text: '志愿命中', tone: 'success' },
    ALLOCATION_RANDOM: { text: '随机分配', tone: 'primary' },
    UNASSIGNED: { text: '未分配', tone: 'warning' },
  }
