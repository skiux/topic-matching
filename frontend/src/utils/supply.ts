import type { components } from '@/api/schema'

export type Supply = components['schemas']['SupplyResponse']

/** Whether there are enough free places for the students who still need one, in total or for a major */
export function enough(places: { freePlaces: number; unmatched: number }): boolean {
  return places.freePlaces >= places.unmatched
}

/** Whether the administrator has to give a reason to go on (BR-08) */
export function isShort(supply: Supply): boolean {
  return ![supply, ...supply.majors].every(enough)
}
