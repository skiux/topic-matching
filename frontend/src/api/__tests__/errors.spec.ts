import { describe, expect, it } from 'vitest'
import { fakeServer, problem, type FakeResponse } from '@/__tests__/testApp'
import { errorText } from '../errors'
import http from '../http'

async function textFor(response: FakeResponse | undefined) {
  fakeServer({ 'GET /api/any': () => response })
  return errorText(await http.get('/any').catch((error) => error))
}

describe('错误码到提示文字的映射', () => {
  it.each([
    [401, 'UNAUTHENTICATED', '登录已失效，请重新登录'],
    [403, 'ACCESS_DENIED', '没有权限执行此操作'],
    [400, 'VALIDATION_FAILED', '提交的内容不符合要求，请检查后重试'],
    [404, 'NOT_FOUND', '请求的内容不存在'],
    [409, 'STAGE_CLOSED', '当前阶段不允许此操作'],
    [500, 'INTERNAL_ERROR', '操作失败，请稍后重试（追踪号：trace-1）'],
    [409, 'UNKNOWN_CODE', '操作失败，请稍后重试（追踪号：trace-1）'],
  ])('%i %s：%s', async (status, code, text) => {
    expect(await textFor(problem(status, code))).toBe(text)
  })

  it('响应不是 ProblemDetail 时没有追踪号，例如代理返回的 502', async () => {
    expect(await textFor({ status: 502, body: '<html></html>' })).toBe('操作失败，请稍后重试')
    expect(await textFor({ status: 502 })).toBe('操作失败，请稍后重试')
  })

  it('没有收到响应时提示检查网络', async () => {
    expect(await textFor(undefined)).toBe('无法连接服务器，请检查网络后重试')
  })
})
