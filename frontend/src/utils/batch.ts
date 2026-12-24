import type {
  Batch,
  BatchDetails,
  Round,
  RoundSettings,
  StageRef,
  StageWindow,
  UpdateRoundsRequest,
} from '@/api/batches'
import type { Participant } from '@/api/participants'
import { BATCH_STATUSES } from '@/utils/status'
import { formatTime } from '@/utils/time'

/** The names that the server uses in its messages, in the order of the stages */
const STAGE_NAMES: Record<StageRef['stage'], string> = {
  TOPIC_REVIEW: '出题与审核期',
  FILLING: '填报',
  PROCESSING_1: '第 1 处理分段',
  PROCESSING_2: '第 2 处理分段',
  PROCESSING_3: '第 3 处理分段',
  CONFIRMING: '确认',
  CLOSED: '关闭',
  PREF_FILLING: '调剂志愿填报',
  PREF_CLOSED: '待冻结',
  FROZEN: '已冻结',
  COMMITTED: '已提交',
  SKIPPED: '已跳过',
}
const STAGES = Object.keys(STAGE_NAMES)

/** Stages that only the allocation round has and whose names do not say so */
const ALLOCATION_STAGES: StageRef['stage'][] = ['PREF_CLOSED', 'FROZEN', 'COMMITTED', 'SKIPPED']

export function stageName({ roundNo, stage }: StageRef): string {
  const allocation = ALLOCATION_STAGES.includes(stage) ? '调剂' : ''
  return `${roundNo ? `第 ${roundNo} 轮${allocation}` : ''}${STAGE_NAMES[stage] ?? stage}`
}

/** For teachers and students; a batch has no stage once it is closed */
export function presentStage({ currentStage, status }: Batch): string {
  return currentStage ? stageName(currentStage) : BATCH_STATUSES[status].text
}

/** The time window of the present stage; undefined if it has none */
export function presentWindow({ currentStage, stages }: BatchDetails): StageWindow | undefined {
  return stages.find(
    ({ roundNo, stage }) => stage === currentStage?.stage && roundNo === currentStage.roundNo,
  )
}

/** A stage goes on after its end until the administrator ends it, but nothing can be done in it */
export function deadline(endAt: string): string {
  const over = Date.parse(endAt) <= Date.now()
  return over
    ? `已于 ${formatTime(endAt)}（北京时间）截止，等待管理员推进`
    : `${formatTime(endAt)}（北京时间）截止`
}

/** The defaults of rule-parameters.md, section 1, for a round that is added */
const NEW_ROUND: RoundSettings = { preferenceLimit: 3, defaultApplicationLimit: 6 }

export function settingsOf(batch: BatchDetails): UpdateRoundsRequest {
  const settings = batch.rounds.map(({ preferenceLimit, defaultApplicationLimit }) => ({
    preferenceLimit,
    defaultApplicationLimit,
  }))
  // The allocation round is always there and always the last one
  return { dualSelectionRounds: settings.slice(0, -1), allocationRound: settings.at(-1)! }
}

/** The first `count` dual selection rounds; missing ones are taken from the batch or the defaults */
export function resizeRounds(rounds: RoundSettings[], count: number, batch: BatchDetails) {
  const saved = settingsOf(batch).dualSelectionRounds
  return Array.from({ length: count }, (_, i) => rounds[i] ?? saved[i] ?? { ...NEW_ROUND })
}

// What is frozen according to BR-02. Each function returns the reason, or undefined if it can still
// be changed. The server has the last word.

const BATCH_CLOSED = '批次已结束，不能再修改'

export function roundCountFrozen({ status, rounds }: BatchDetails): string | undefined {
  if (status === 'CLOSED') return BATCH_CLOSED
  return rounds[0]?.stage ? '第一轮填报已经开始，不能再修改双选轮数' : undefined
}

/** @param round undefined if it has not been saved yet */
export function roundFrozen({ status }: BatchDetails, round?: Round): string | undefined {
  if (status === 'CLOSED') return BATCH_CLOSED
  return round?.stage ? '本轮填报已经开始，不能再修改' : undefined
}

export function windowFrozen(
  { status, rounds }: BatchDetails,
  { roundNo, stage }: StageWindow,
): string | undefined {
  if (status === 'CLOSED') return BATCH_CLOSED
  const present = rounds.find((round) => round.roundNo === roundNo)?.stage
  const begun = roundNo
    ? present && STAGES.indexOf(present) >= STAGES.indexOf(stage)
    : status !== 'DRAFT'
  return begun ? '阶段已经开始，不能再修改时间窗' : undefined
}

/** Participants, quotas and topics */
export function batchFrozen({ status, currentStage }: BatchDetails): string | undefined {
  if (status === 'CLOSED') return BATCH_CLOSED
  return currentStage?.stage === 'FROZEN' ? '调剂冻结期间不能修改' : undefined
}

/** Import and removal */
export function participantsFixed(batch: BatchDetails): string | undefined {
  if (batch.status === 'CLOSED') return BATCH_CLOSED
  return batch.rounds[0]?.stage ? '第一轮填报已经开始，不能再导入或删除参与学生' : undefined
}

/** The major of a student in the list of participants; the server also checks the open applications */
export function snapshotFrozen(
  batch: BatchDetails,
  { matchStatus }: Participant,
): string | undefined {
  const admitted = batch.rounds[0]?.stage && matchStatus === 'MATCHED'
  return batchFrozen(batch) ?? (admitted ? '学生已有录取，不能更正名单中的专业' : undefined)
}
