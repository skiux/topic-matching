import type { CurrentRound, StudentTopic } from '@/api/studentTopics'

/** Whether the round is in the stage for applications; the time of the stage can already be over */
export function isFilling(round?: CurrentRound | null): boolean {
  return round?.stage === 'FILLING' || round?.stage === 'PREF_FILLING'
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
      return isFilling(round) ? '本轮填报已截止，只能浏览' : '现在不是填报阶段，只能浏览'
    case 'STUDENT_ALREADY_ADMITTED':
      return '您已匹配，只能浏览'
    case 'STUDENT_EXCLUDED_FROM_BATCH':
      return '您已退出本批次，只能浏览'
    case 'PREFERENCE_LIMIT_REACHED':
      return `已报满 ${round.preferenceLimit} 个志愿`
    default:
      return '现在不能提交志愿，只能浏览'
  }
}
