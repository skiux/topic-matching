import dayjs from 'dayjs'
import timezone from 'dayjs/plugin/timezone'
import utc from 'dayjs/plugin/utc'

dayjs.extend(utc)
dayjs.extend(timezone)

/** Has to be the same as app.business-zone of the backend (ADR 0003) */
const BUSINESS_ZONE = 'Asia/Shanghai'

/**
 * The offset of the business time zone in minutes. Nothing else is taken from tz(): the time of day
 * that it returns is wrong if the clocks of the browser's own time zone skip that time when daylight
 * saving begins.
 */
function businessOffset(time: string): number {
  return dayjs.utc(time).tz(BUSINESS_ZONE).utcOffset()
}

/** Formats an ISO 8601 instant in the business time zone */
export function formatTime(instant: string, format = 'YYYY-MM-DD HH:mm'): string {
  return dayjs.utc(instant).add(businessOffset(instant), 'minute').format(format)
}

/**
 * The instant at which it is the given time in the business time zone, written like those of the
 * server, so that a time compares equal after it has been changed back.
 *
 * @param time like 2026-12-20T09:00. The offset is that of the same time in UTC, which is right as
 *   long as the zone does not change its offset; Asia/Shanghai has not done so since 1991.
 */
export function parseTime(time: string): string {
  return dayjs.utc(time).subtract(businessOffset(time), 'minute').format()
}
