import type { BatchDetails, StageRef, StageWindow } from '@/api/batches'

const window = (roundNo: number | null, stage: StageRef['stage'], from: string, to: string) =>
  ({ roundNo, stage, startAt: `${from}T01:00:00Z`, endAt: `${to}T01:00:00Z` }) as StageWindow

/** A draft with one dual selection round, K = 1; every stage changes at 09:00 in Shanghai */
export function draft(): BatchDetails {
  return {
    id: 7,
    name: '2027 届',
    status: 'DRAFT',
    createdAt: '2026-12-20T16:30:00Z',
    currentStage: null,
    rounds: [
      {
        id: 1,
        roundNo: 1,
        type: 'DUAL_SELECTION',
        status: 'NOT_STARTED',
        stage: null,
        preferenceLimit: 1,
        defaultApplicationLimit: 6,
      },
      {
        id: 2,
        roundNo: 2,
        type: 'ALLOCATION',
        status: 'NOT_STARTED',
        stage: null,
        preferenceLimit: 3,
        defaultApplicationLimit: null,
      },
    ],
    stages: [
      window(null, 'TOPIC_REVIEW', '2026-12-25', '2027-01-01'),
      window(1, 'FILLING', '2027-01-01', '2027-01-04'),
      window(1, 'PROCESSING_1', '2027-01-04', '2027-01-06'),
      window(1, 'CONFIRMING', '2027-01-06', '2027-01-08'),
      window(2, 'PREF_FILLING', '2027-01-08', '2027-01-10'),
    ],
  }
}

/** The review of the topics is going on */
export function started(): BatchDetails {
  return {
    ...draft(),
    status: 'IN_PROGRESS',
    currentStage: { roundNo: null, stage: 'TOPIC_REVIEW' },
  }
}

/** The first round is in the given stage */
export function inFirstRound(stage: StageRef['stage']): BatchDetails {
  const batch = started()
  Object.assign(batch.rounds[0]!, { status: 'IN_PROGRESS', stage })
  return { ...batch, currentStage: { roundNo: 1, stage } }
}

/** The first round is closed and the allocation round, which has the id 2, is in the given stage */
export function inAllocationRound(stage: StageRef['stage']): BatchDetails {
  const batch = inFirstRound('CLOSED')
  const closed = stage === 'COMMITTED' || stage === 'SKIPPED'
  batch.rounds[0]!.status = 'CLOSED'
  Object.assign(batch.rounds[1]!, { status: closed ? 'CLOSED' : 'IN_PROGRESS', stage })
  return { ...batch, currentStage: { roundNo: 2, stage } }
}
