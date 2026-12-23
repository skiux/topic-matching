import { describe, expect, it } from 'vitest'
import { fakeServer, openApp, problem, type FakeResponse } from '@/__tests__/testApp'

const batch = (id: number, name: string, stage: object | null, stageEndAt: string | null) => ({
  id,
  name,
  status: stage ? 'IN_PROGRESS' : 'CLOSED',
  createdAt: '2026-12-20T16:30:00Z',
  currentStage: stage,
  stageEndAt,
})

const BATCHES = [
  batch(3, '2028 届', { roundNo: 1, stage: 'FILLING' }, '2027-01-03T16:30:00Z'),
  batch(2, '2027 届', { roundNo: null, stage: 'TOPIC_REVIEW' }, null),
  batch(1, '2026 届', null, null),
]

async function openHome(role: 'TEACHER' | 'STUDENT', batches: FakeResponse) {
  fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'user', role } }),
    'GET /api/batches': () => batches,
  })
  return openApp(`/${role.toLowerCase()}`)
}

describe('首页', () => {
  it('显示当前用户和角色，列出批次的当前阶段和截止时间，不显示代码，时间按 Asia/Shanghai 显示', async () => {
    const page = await openHome('TEACHER', { status: 200, body: BATCHES })

    expect(page.get('header').text()).toContain('user（教师）')
    expect(
      page.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text())),
    ).toEqual([
      ['2028 届', '第 1 轮填报', '2027-01-04 00:30'],
      ['2027 届', '出题与审核期', '—'],
      ['2026 届', '已结束', '—'],
    ])
  })

  it.each([
    ['TEACHER', '/teacher/batches/3/topics'],
    ['STUDENT', '/student/batches/3/topics'],
  ] as const)('角色为 %s 时，批次链接到本角色的题目页面', async (role, href) => {
    const page = await openHome(role, { status: 200, body: BATCHES })

    expect(page.get('tbody a').attributes('href')).toBe(href)
  })

  it.each([
    ['TEACHER', '分配名额后'],
    ['STUDENT', '参与名单后'],
  ] as const)('角色为 %s 且没有批次时，说明什么时候会有', async (role, reason) => {
    const page = await openHome(role, { status: 200, body: [] })

    expect(page.get('main').text()).toContain('暂无批次')
    expect(page.get('main').text()).toContain(reason)
  })

  it('批次加载失败时提示原因，不显示“暂无批次”', async () => {
    const page = await openHome('TEACHER', problem(500, 'INTERNAL_ERROR'))

    expect(page.text()).toContain('操作失败，请稍后重试（追踪号：trace-1）')
    expect(page.text()).not.toContain('暂无批次')
  })
})
