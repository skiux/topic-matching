import { describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { button, fakeServer, field, openApp, problem, type FakeResponse } from '@/__tests__/testApp'
import { draft, started } from './batchData'

const admin = () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } })

describe('批次列表', () => {
  it('从 /admin 进入，菜单标出当前页面，列出批次的状态、当前阶段和截止时间', async () => {
    fakeServer({
      'GET /api/auth/me': admin,
      'GET /api/batches': () => ({
        status: 200,
        body: [
          { ...draft(), id: 8, name: '2028 届', stageEndAt: null },
          { ...started(), stageEndAt: '2099-01-01T01:00:00Z' },
          { ...started(), id: 6, name: '2026 届', stageEndAt: '2026-01-01T01:00:00Z' },
        ],
      }),
      'GET /api/admin/batches/7': () => ({ status: 200, body: started() }),
    })

    const page = await openApp('/admin')

    expect(location.pathname).toBe('/admin/batches')
    expect(page.get('nav[aria-label="主导航"] [aria-current]').text()).toBe('批次')
    expect(
      page.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text())),
    ).toEqual([
      ['2028 届', '草稿', '—', '—', '2026-12-21 00:30'],
      ['2027 届', '进行中', '出题与审核期', '2099-01-01 09:00', '2026-12-21 00:30'],
      [
        '2026 届',
        '进行中',
        '出题与审核期',
        expect.stringMatching(/^2026-01-01 09:00\s*已截止，等待推进$/),
        '2026-12-21 00:30',
      ],
    ])

    expect(page.findAll('tbody .el-tag').map((tag) => tag.attributes('title'))).toEqual([
      'DRAFT',
      'IN_PROGRESS',
      'IN_PROGRESS',
    ])
    expect(page.get('main').text()).toContain('时间均为北京时间')

    await page.findAll('tbody a')[1]!.trigger('click')
    await flushPromises()
    expect(location.pathname).toBe('/admin/batches/7')
    expect(page.get('h1').text()).toBe('2027 届')
    expect(page.get('nav[aria-label="主导航"] [aria-current]').text()).toBe('批次')
  })

  it('没有批次时显示“暂无批次”', async () => {
    fakeServer({ 'GET /api/auth/me': admin })

    const page = await openApp('/admin/batches')

    expect(page.get('main').text()).toContain('暂无批次')
  })
})

describe('新建批次', () => {
  async function openForm(respond: () => FakeResponse) {
    const requests = fakeServer({
      'GET /api/auth/me': admin,
      'POST /api/admin/batches': respond,
      'GET /api/admin/batches/7': () => ({ status: 200, body: draft() }),
    })
    const page = await openApp('/admin/batches')
    await button(page, '新建批次').trigger('click')
    await flushPromises()
    return { page, requests }
  }

  it('默认 2 个双选轮，开始时间按北京时间换算；建立后进入批次页面（AC-01）', async () => {
    const { page, requests } = await openForm(() => ({ status: 201, body: draft() }))

    await field(page, '名称').setValue('2027 届')
    await field(page, '出题与审核期的开始时间（北京时间）').setValue('2026-12-25T09:00')
    await page.get('form').trigger('submit')
    await flushPromises()

    const request = requests.find(({ method }) => method === 'POST')
    expect(JSON.parse(request!.body!)).toEqual({
      name: '2027 届',
      dualSelectionRoundCount: 2,
      topicReviewStartAt: '2026-12-25T01:00:00Z',
    })
    expect(location.pathname).toBe('/admin/batches/7')
    expect(page.get('h1').text()).toBe('2027 届')
  })

  it('字段的错误显示在字段旁，输入的内容保留', async () => {
    const errors = [{ field: 'name', reason: '不能为空' }]
    const { page } = await openForm(() => problem(400, 'VALIDATION_FAILED', { errors }))
    await field(page, '名称').setValue(' ')

    await page.get('form').trigger('submit')
    await flushPromises()

    // Element Plus shows it after a short delay
    await vi.waitFor(() => expect(page.get('form').text()).toContain('不能为空'))
    expect(field(page, '名称').element.value).toBe(' ')
    expect(button(page, '建立批次').element.disabled).toBe(false)
  })
})
