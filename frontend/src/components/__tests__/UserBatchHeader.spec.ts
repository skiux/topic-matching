import { describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import type { Batch } from '@/api/batches'
import { fakeServer, openApp } from '@/__tests__/testApp'
import { round } from '@/views/student/__tests__/studentData'

const batch = (fields: Partial<Batch> = {}): Batch => ({
  id: 7,
  name: '2027 届',
  status: 'IN_PROGRESS',
  createdAt: '2026-12-20T01:00:00Z',
  currentStage: { roundNo: 1, stage: 'FILLING' },
  stageEndAt: '2099-03-10T04:00:00Z',
  ...fields,
})

async function openPage(role: 'STUDENT' | 'TEACHER', batches: Batch[]) {
  fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role } }),
    'GET /api/batches': () => ({ status: 200, body: batches }),
    'GET /api/publications': () => ({ status: 200, body: [] }),
  })
  return openApp(`/${role.toLowerCase()}/batches/7/publications`)
}

describe('学生和教师的批次页头', () => {
  it.each([
    ['STUDENT', ['可选题目', '我的志愿', '录取结果', '公示']],
    ['TEACHER', ['我的题目', '处理申请', '录取结果', '公示']],
  ] as const)('%s 看到批次的当前阶段、截止时间和本角色的页面', async (role, titles) => {
    const page = await openPage(role, [batch({ id: 6, name: '2026 届' }), batch()])

    expect(page.get('h1').text()).toBe('2027 届')
    expect(page.get('main header .el-tag').text()).toBe('进行中')
    // The code is for administrators only (SRS 6.1)
    expect(page.get('main header .el-tag').attributes('title')).toBeUndefined()
    expect(page.get('main header').text()).toContain('当前阶段：第 1 轮填报')
    expect(page.get('main header').text()).toContain('2099-03-10 12:00（北京时间）截止')
    expect(page.findAll('main nav a').map((link) => link.text())).toEqual(titles)
    expect(page.get('main nav a[aria-current="page"]').text()).toBe('公示')
  })

  it('截止时间已过、尚未推进时说明正在等待管理员', async () => {
    const page = await openPage('STUDENT', [batch({ stageEndAt: '2026-01-01T01:00:00Z' })])

    expect(page.get('main').text()).toContain(
      '已于 2026-01-01 09:00（北京时间）截止，等待管理员推进',
    )
  })

  it('页面的数据显示阶段已变化时，页头随之更新', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
    let stage: 'FILLING' | 'PROCESSING_1' = 'FILLING'
    fakeServer({
      'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role: 'STUDENT' } }),
      'GET /api/batches': () => ({
        status: 200,
        body: [batch({ currentStage: { roundNo: 1, stage } })],
      }),
      'GET /api/student/topics': () => ({
        status: 200,
        body: { round: round({ stage }), topics: { items: [], total: 0 } },
      }),
    })
    const page = await openApp('/student/batches/7/topics')

    stage = 'PROCESSING_1'
    vi.advanceTimersByTime(20_000)
    await flushPromises()

    expect(page.get('main').text()).toContain('当前阶段：第 1 轮第 1 处理分段')
    vi.useRealTimers()
  })

  it('没有截止时间的阶段只显示阶段', async () => {
    const page = await openPage('STUDENT', [
      batch({ currentStage: { roundNo: 1, stage: 'CLOSED' }, stageEndAt: null }),
    ])

    expect(page.get('main').text()).toContain('当前阶段：第 1 轮关闭')
    expect(page.get('main').text()).not.toContain('截止')
  })
})
