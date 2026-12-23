import { flushPromises } from '@vue/test-utils'
import type { CurrentRound } from '@/api/studentTopics'

/** The first round while students can apply */
export const round = (fields: Partial<CurrentRound> = {}): CurrentRound => ({
  id: 1,
  roundNo: 1,
  stage: 'FILLING',
  stageEndAt: '2027-03-10T04:00:00Z',
  preferenceLimit: 3,
  activeApplications: 1,
  unavailableReason: null,
  ...fields,
})

/** The allocation round, here the third one, while students can submit preferences */
export const allocationRound = (fields: Partial<CurrentRound> = {}): CurrentRound =>
  round({ id: 3, roundNo: 3, stage: 'PREF_FILLING', ...fields })

/** The user returns to the window */
export async function focus() {
  window.dispatchEvent(new Event('focus'))
  await flushPromises()
}
