import type { CurrentRound, StudentTopic } from '@/api/studentTopics'
import type { Status } from '@/utils/status'

export const APPLIED: Status = { text: '本人已报', tone: 'primary' }

/** Whether the round is in the stage for applications; the time of the stage can already be over */
export function isFilling(round?: CurrentRound | null): boolean {
  return round?.stage === 'FILLING' || round?.stage === 'PREF_FILLING'
}

/** Whether it is the allocation round; one that is skipped never becomes the present round */
export function isAllocation({ stage }: CurrentRound): boolean {
  return ['PREF_FILLING', 'PREF_CLOSED', 'FROZEN', 'COMMITTED'].includes(stage)
}

/** Whether the student can submit preferences for the allocation, or at least change them */
export function choosesPreferences({ stage, unavailableReason }: CurrentRound): boolean {
  return (
    stage === 'PREF_FILLING' &&
    (!unavailableReason || unavailableReason === 'PREFERENCE_LIMIT_REACHED')
  )
}

/** For StatList. Later the applications end one by one, so that their number would only confuse. */
export function roundFigures(round: CurrentRound): { label: string; value: string }[] {
  const allocation = isAllocation(round)
  const name = { label: '轮次', value: allocation ? '调剂' : `第 ${round.roundNo} 轮` }
  if (!isFilling(round)) return [name]
  const label = allocation ? '已报调剂志愿' : '本轮已报志愿'
  return [name, { label, value: `${round.activeApplications} / ${round.preferenceLimit}` }]
}

// The reasons of the server are error codes; the texts follow decision 0017

/** Why the student cannot choose the topic; undefined if nothing prevents it */
export function topicReason(topic: StudentTopic): string | undefined {
  switch (topic.unavailableReason) {
    case null:
      return undefined
    case 'APPLICATION_LIMIT_REACHED':
      return `选报已满（${topic.activeApplications} / ${topic.applicationLimit}）`
    case 'TOPIC_QUOTA_EXHAUSTED':
      return '题目已录满'
    case 'MAJOR_QUOTA_EXHAUSTED':
      return '本专业配额已满'
    case 'REAPPLY_NOT_ALLOWED':
      return '已被退回或已拒绝，不能再报'
    // The student was taken out of the batch, which cancelled the application, and then readmitted
    case 'INVALID_STATE_TRANSITION':
      return '本轮报过这道题，不能再报'
    default:
      return '暂不可报'
  }
}

/** Why the student cannot submit any application at present; undefined if nothing prevents it */
export function roundReason(round: CurrentRound): string | undefined {
  switch (round.unavailableReason) {
    case null:
      return undefined
    case 'STAGE_CLOSED':
      return closedReason(round)
    case 'STUDENT_ALREADY_ADMITTED':
      return '您已匹配，只能浏览'
    case 'STUDENT_EXCLUDED_FROM_BATCH':
      return '您已退出本批次，只能浏览'
    case 'PREFERENCE_LIMIT_REACHED':
      return `您已报满 ${round.preferenceLimit} 个志愿`
    default:
      return '现在不能提交志愿，只能浏览'
  }
}

function closedReason({ stage }: CurrentRound): string {
  switch (stage) {
    case 'FILLING':
    case 'PREF_FILLING':
      return '本轮填报已截止，只能浏览'
    case 'PREF_CLOSED':
    case 'FROZEN':
      return '调剂志愿填报已结束，等待调剂结果'
    case 'COMMITTED':
      return '调剂已结束'
    default:
      return '现在不是填报阶段，只能浏览'
  }
}
