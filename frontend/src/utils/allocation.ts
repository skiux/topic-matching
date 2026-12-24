import type { components } from '@/api/schema'

type Miss = components['schemas']['PreferenceMissResponse']

/** docs/design/allocation.md, section 2.5 */
const MISS_REASONS: Record<Miss['reason'], string> = {
  TOPIC_FULL: '题目已录满',
  MAJOR_QUOTA_FULL: '本专业配额已满',
  NOT_ASSIGNABLE: '不满足调剂条件',
}

/** Why a preference was not met, for example 第 1 志愿：题目已录满 */
export function missText({ preferenceRank, reason }: Miss): string {
  return `第 ${preferenceRank} 志愿：${MISS_REASONS[reason]}`
}
