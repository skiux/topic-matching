import { describe, expect, it } from 'vitest'
import { fakeServer, openApp, problem, type FakeResponse } from '@/__tests__/testApp'

async function openHome(batches: FakeResponse) {
  fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'teacher', role: 'TEACHER' } }),
    'GET /api/batches': () => batches,
  })
  return openApp('/teacher')
}

describe('首页', () => {
  it('显示当前用户和角色，列出批次，时间按 Asia/Shanghai 显示', async () => {
    const page = await openHome({
      status: 200,
      body: [
        { id: 2, name: '2027 届', createdAt: '2026-12-20T16:30:00Z' },
        { id: 1, name: '2026 届', createdAt: '2025-12-20T01:00:00Z' },
      ],
    })

    expect(page.get('header').text()).toContain('teacher（教师）')
    expect(
      page.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text())),
    ).toEqual([
      ['2027 届', '2026-12-21 00:30'],
      ['2026 届', '2025-12-20 09:00'],
    ])
  })

  it('没有批次时显示“暂无批次”', async () => {
    const page = await openHome({ status: 200, body: [] })

    expect(page.get('main').text()).toContain('暂无批次')
  })

  it('批次加载失败时提示原因，不显示“暂无批次”', async () => {
    const page = await openHome(problem(500, 'INTERNAL_ERROR'))

    expect(page.text()).toContain('操作失败，请稍后重试（追踪号：trace-1）')
    expect(page.text()).not.toContain('暂无批次')
  })
})
