import dayjs from 'dayjs'
import timezone from 'dayjs/plugin/timezone'
import utc from 'dayjs/plugin/utc'

dayjs.extend(utc)
dayjs.extend(timezone)

/** Has to be the same as app.business-zone of the backend (ADR 0003) */
const BUSINESS_ZONE = 'Asia/Shanghai'

/** Formats an ISO 8601 instant in the business time zone */
export function formatTime(instant: string): string {
  // Only the offset is taken from tz(). The time of day that it returns is wrong if the clocks of
  // the browser's own time zone skip that time when daylight saving begins.
  const offset = dayjs(instant).tz(BUSINESS_ZONE).utcOffset()
  return dayjs.utc(instant).add(offset, 'minute').format('YYYY-MM-DD HH:mm')
}
