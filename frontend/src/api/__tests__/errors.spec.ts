import { describe, expect, it } from 'vitest'
import { fakeServer, problem, type FakeResponse } from '@/__tests__/testApp'
import { errorText, fieldErrors } from '../errors'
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
    [409, 'INVALID_STATE_TRANSITION', '当前状态不允许此操作'],
    [409, 'UNKNOWN_CODE', '操作失败，请稍后重试（追踪号：trace-1）'],
  ])('%i %s：%s', async (status, code, text) => {
    expect(await textFor(problem(status, code))).toBe(text)
  })

  it('服务器说明了具体原因时显示这个原因', async () => {
    const title = '当前阶段不允许此操作'
    const detail = '第一轮填报已经开始，不能再修改双选轮数'
    expect(await textFor(problem(409, 'STAGE_CLOSED', { title, detail }))).toBe(detail)
  })

  it('服务器只重复错误码的标题时，优先用本页的文字，没有时显示标题', async () => {
    const repeat = (text: string) => ({ title: text, detail: text })
    expect(await textFor(problem(401, 'UNAUTHENTICATED', repeat('身份认证未通过')))).toBe(
      '登录已失效，请重新登录',
    )
    expect(await textFor(problem(409, 'TOPIC_QUOTA_EXHAUSTED', repeat('该题目已录满')))).toBe(
      '该题目已录满',
    )
    expect(await textFor(problem(500, 'INTERNAL_ERROR', repeat('服务器内部错误')))).toBe(
      '操作失败，请稍后重试（追踪号：trace-1）',
    )
  })

  it('errors[] 中的字段和原因附在文字之后，也可以按字段取出', async () => {
    const response = problem(400, 'VALIDATION_FAILED', {
      title: '请求参数不合法',
      detail: '部分字段没有通过校验',
      errors: [
        { field: 'name', reason: '不能为空' },
        { field: null, reason: '整体不合法' },
      ],
    })
    expect(await textFor(response)).toBe('部分字段没有通过校验（name：不能为空；整体不合法）')

    fakeServer({ 'GET /api/any': () => response })
    const error = await http.get('/any').catch((error) => error)
    expect(fieldErrors(error).name).toBe('不能为空')
  })

  it('响应不是 ProblemDetail 时没有追踪号，例如代理返回的 502', async () => {
    expect(await textFor({ status: 502, body: '<html></html>' })).toBe('操作失败，请稍后重试')
    expect(await textFor({ status: 502 })).toBe('操作失败，请稍后重试')
  })

  it('没有收到响应时提示检查网络', async () => {
    expect(await textFor(undefined)).toBe('无法连接服务器，请检查网络后重试')
  })
})
