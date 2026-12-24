import { describe, expect, it } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import type { BatchDetails } from '@/api/batches'
import type { RoundStatistics } from '@/api/roundStatistics'
import { click, fakeServer, field, openApp } from '@/__tests__/testApp'
import { draft, inFirstRound, started } from './batchData'

const statistics = (fields: Partial<RoundStatistics> = {}): RoundStatistics => ({
  participants: { UNMATCHED: 2, MATCHED: 1, ALLOCATING: 0, MANUAL: 0, EXCLUDED: 0 },
  applications: {
    SUBMITTED: 3,
    WITHDRAWN: 1,
    RETURNED: 0,
    ADMITTED: 0,
    CONFIRMED: 0,
    CANCELLED: 0,
  },
  admissions: { PENDING: 0, EFFECTIVE: 0, CANCELLED: 0, REVOKED: 0 },
  settlement: null,
  topics: {
    items: [
      {
        id: 5,
        title: '选题系统',
        teacherName: '李老师',
        capacity: 2,
        occupied: 1,
        applicationLimit: 6,
        activeApplications: 3,
        firstChoices: 2,
        secondChoices: 1,
        thirdChoices: 0,
      },
    ],
    total: 45,
  },
  ...fields,
})

/** The first round, K = 2, is over and the second one, K = 3, is going on */
function inSecondRound(): BatchDetails {
  const batch = inFirstRound('CLOSED')
  Object.assign(batch.rounds[0]!, { status: 'CLOSED', preferenceLimit: 2 })
  batch.rounds.splice(1, 0, {
    ...draft().rounds[0]!,
    id: 5,
    roundNo: 2,
    status: 'IN_PROGRESS',
    stage: 'FILLING',
    preferenceLimit: 3,
  })
  return { ...batch, currentStage: { roundNo: 2, stage: 'FILLING' } }
}

async function openStatistics(batch: BatchDetails) {
  const settled = statistics({
    settlement: { unmatched: 4, freePlaces: 6, settledAt: '2027-01-08T01:00:00Z' },
  })
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: batch }),
    'GET /api/admin/rounds/1/statistics': () => ({ status: 200, body: settled }),
    'GET /api/admin/rounds/5/statistics': () => ({ status: 200, body: statistics() }),
  })
  const page = await openApp('/admin/batches/7/statistics')
  return {
    page,
    urls: () => requests.map(({ url }) => url).filter((url) => url.includes('/statistics')),
  }
}

/** The heading of each group and its figures */
const groups = (page: DOMWrapper<Element>) =>
  page
    .findAll('main .groups > div')
    .map((group) => group.findAll('h3, dt, dd, p').map((part) => part.text()))

const table = (page: DOMWrapper<Element>) =>
  page
    .findAll('main tr')
    .map((row) => row.findAll('th, td').map((cell) => cell.text()))
    .filter((cells) => cells.length)

describe('轮次统计', () => {
  it('先显示最近开始的一轮：各状态的数量，各题按志愿顺位的有效志愿数（AC-78 ④）', async () => {
    const { page } = await openStatistics(inSecondRound())

    const text = page.get('main').text()
    expect(text).toContain('第 2 轮（双选）')
    expect(text).toContain('阶段：填报')
    expect(groups(page)).toEqual([
      ['参与学生（现在）', '未匹配', '2', '已匹配', '1'],
      ['本轮志愿', '已提交', '3', '已撤回', '1'],
      ['本轮录取', '无'],
    ])
    expect(page.findAll('main dl > div').map((figure) => figure.attributes('title'))).toEqual([
      'UNMATCHED',
      'MATCHED',
      'SUBMITTED',
      'WITHDRAWN',
    ])
    expect(table(page)).toEqual([
      ['题目', '指导教师', '已占用 / 容量', '有效志愿 / 上限', '第一志愿', '第二志愿', '第三志愿'],
      ['选题系统', '李老师', '1 / 2', '3 / 6', '2', '1', '0'],
    ])
    expect(page.get('main tbody a').attributes('href')).toBe('/admin/topics/5')
  })

  it('可以改看已结算的轮次：显示结算时的人数和余量，志愿列数等于该轮的 K', async () => {
    const { page, urls } = await openStatistics(inSecondRound())

    await page.get<HTMLInputElement>('main input[type="radio"][value="1"]').setValue()

    await expect.poll(() => urls().at(-1)).toContain('/rounds/1/statistics?page=1')
    expect(groups(page).at(-1)).toEqual([
      '结算时（2027-01-08 09:00）',
      '未匹配',
      '4',
      '可录余量',
      '6',
    ])
    expect(table(page)[0]).toHaveLength(6)
  })

  it('查找和分页在服务端完成，新的查找从第一页开始', async () => {
    const { page, urls } = await openStatistics(inSecondRound())

    await click(page.get('.el-pagination .btn-next'))
    await field(page, '题目名称或教师姓名包含').setValue(' 系统 ')
    await page.get('main form').trigger('submit')
    await flushPromises()

    expect(urls()).toEqual([
      '/api/admin/rounds/5/statistics?page=1&size=20',
      '/api/admin/rounds/5/statistics?page=2&size=20',
      `/api/admin/rounds/5/statistics?keyword=${encodeURIComponent('系统')}&page=1&size=20`,
    ])
  })

  it('第一轮开始前说明什么时候可以查看', async () => {
    const { page, urls } = await openStatistics(started())

    expect(page.get('main').text()).toContain('第一轮填报开始后可以查看统计')
    expect(urls()).toEqual([])
  })
})
