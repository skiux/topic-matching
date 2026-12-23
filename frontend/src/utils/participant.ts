import type { Participant } from '@/api/participants'

type MatchStatus = Participant['matchStatus']

const MATCH_STATUS_NAMES: Record<MatchStatus, string> = {
  UNMATCHED: '未匹配',
  MATCHED: '已匹配',
  ALLOCATING: '调剂中',
  MANUAL: '兜底中',
  EXCLUDED: '已排除',
}

export const MATCH_STATUSES = Object.keys(MATCH_STATUS_NAMES) as MatchStatus[]

export function matchStatusText(status: MatchStatus): string {
  return `${MATCH_STATUS_NAMES[status]}（${status}）`
}
