import type { ReviewStatus } from '@/api/topics'

const STATUS_NAMES: Record<ReviewStatus, string> = {
  DRAFT: '草稿',
  PENDING_REVIEW: '待审核',
  APPROVED: '已通过',
  RETURNED: '已退回',
  WITHDRAWN: '已撤下',
}

export const REVIEW_STATUSES = Object.keys(STATUS_NAMES) as ReviewStatus[]

export function reviewStatusText(status: ReviewStatus): string {
  return `${STATUS_NAMES[status]}（${status}）`
}
