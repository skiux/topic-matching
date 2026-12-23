import { describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { fakeServer, problem } from '@/__tests__/testApp'
import http from '../http'

describe('axios 实例', () => {
  it('把 XSRF-TOKEN cookie 的值放进 X-XSRF-TOKEN 请求头', async () => {
    document.cookie = 'XSRF-TOKEN=abc; path=/'
    const requests = fakeServer({ 'POST /api/any': () => ({ status: 204 }) })

    await http.post('/any')

    expect(requests[0]?.headers['X-XSRF-TOKEN']).toBe('abc')
  })

  it.each([
    [409, 'STAGE_CLOSED', 1],
    [404, 'NOT_FOUND', 0],
  ])('%i %s 时调用 onConflict %i 次，错误仍交给调用方', async (status, code, calls) => {
    const reload = vi.fn<() => void>()
    fakeServer({ 'GET /api/any': () => problem(status, code) })

    await expect(http.get('/any', { onConflict: reload })).rejects.toMatchObject({ status })

    expect(reload).toHaveBeenCalledTimes(calls)
  })

  it('409 之后重新加载数据又失败时，也提示原因', async () => {
    fakeServer({
      'GET /api/any': () => problem(409, 'STAGE_CLOSED'),
      'GET /api/list': () => problem(500, 'INTERNAL_ERROR'),
    })

    await expect(
      http.get('/any', { onConflict: async () => void (await http.get('/list')) }),
    ).rejects.toMatchObject({ status: 409 })
    await flushPromises()

    expect(document.body.textContent).toContain('操作失败，请稍后重试（追踪号：trace-1）')
  })
})
