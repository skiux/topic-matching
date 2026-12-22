import { afterEach, describe, expect, it, vi } from 'vitest'
import { formatTime } from '../time'

describe('时间显示', () => {
  afterEach(() => vi.unstubAllEnvs())

  it.each(['UTC', 'Asia/Shanghai', 'America/Los_Angeles'])(
    '浏览器时区为 %s 时，仍按 Asia/Shanghai 显示',
    (zone) => {
      vi.stubEnv('TZ', zone)
      expect(Intl.DateTimeFormat().resolvedOptions().timeZone).toBe(zone)

      expect(formatTime('2026-12-20T01:00:00Z')).toBe('2026-12-20 09:00')
      expect(formatTime('2026-12-31T16:30:00Z')).toBe('2027-01-01 00:30')
      // Los Angeles has no 02:30 on this day, because daylight saving begins
      expect(formatTime('2026-03-07T18:30:00Z')).toBe('2026-03-08 02:30')
    },
  )
})
