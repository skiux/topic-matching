import type { components } from '@/api/schema'

type Schemas = components['schemas']
type Miss = Schemas['PreferenceMissResponse']
type Result = Pick<Schemas['StudentAllocationResultResponse'], 'matchType' | 'preferenceRank'>

/** docs/design/allocation.md, section 2.5 */
const MISS_REASONS: Record<Miss['reason'], string> = {
  TOPIC_FULL: '题目已录满',
  MAJOR_QUOTA_FULL: '本专业配额已满',
  NOT_ASSIGNABLE: '不满足调剂条件',
}

export const MATCH_TYPE_NAMES: Record<Result['matchType'], string> = {
  ALLOCATION_PREFERENCE: '志愿命中',
  ALLOCATION_RANDOM: '随机分配',
  UNASSIGNED: '未分配',
}

/** For example 志愿命中（第 2 志愿） */
export function basisText({ matchType, preferenceRank }: Result): string {
  const rank = preferenceRank ? `（第 ${preferenceRank} 志愿）` : ''
  return `${MATCH_TYPE_NAMES[matchType]}${rank}`
}

/** Why a preference was not met, for example 第 1 志愿：题目已录满 */
export function missText({ preferenceRank, reason }: Miss): string {
  return `第 ${preferenceRank} 志愿：${MISS_REASONS[reason]}`
}
