import { isAxiosError, type AxiosError } from 'axios'
import { ElMessage } from 'element-plus'
import type { components } from './schema'

export type ErrorItem = components['schemas']['ErrorItem']
/** The error body; a response of the proxy, such as 502, has none of its fields */
type Problem = Partial<components['schemas']['ProblemResponse']>

/** Texts for codes of SRS 9.5, for errors about which the server says nothing more specific */
const TEXTS: Record<string, string> = {
  UNAUTHENTICATED: '登录已失效，请重新登录',
  ACCESS_DENIED: '没有权限执行此操作',
  VALIDATION_FAILED: '提交的内容不符合要求，请检查后重试',
  NOT_FOUND: '请求的内容不存在',
  STAGE_CLOSED: '当前阶段不允许此操作',
  INVALID_STATE_TRANSITION: '当前状态不允许此操作',
}

export function errorText(error: AxiosError<Problem | null>): string {
  if (!error.response) return '无法连接服务器，请检查网络后重试'
  const { code = '', title, detail, errors = [], traceId } = error.response.data ?? {}
  // A detail that only repeats the title of the code tells no more than the texts above
  const specific = detail !== title ? detail : undefined
  const text = specific || TEXTS[code] || (code !== 'INTERNAL_ERROR' && detail)
  if (!text) return `操作失败，请稍后重试${traceId ? `（追踪号：${traceId}）` : ''}`

  // The forms show the reasons next to the fields; the names of the fields mean nothing to the user
  const reasons = errors.filter(({ field }) => !field).map(({ reason }) => reason)
  return reasons.length ? `${text}（${reasons.join('；')}）` : text
}

/** The reasons by field, for the forms to show them next to the fields */
export function fieldErrors(error: unknown): Record<string, string> {
  const items = (isAxiosError<Problem | null>(error) && error.response?.data?.errors) || []
  return Object.fromEntries(items.map(({ field, reason }) => [field, reason]))
}

/** What is wrong in a file that has been rejected; undefined if the error is a different one */
export function importErrors(error: unknown): ErrorItem[] | undefined {
  const problem = isAxiosError<Problem | null>(error) ? error.response?.data : undefined
  return problem?.code === 'IMPORT_INVALID' ? problem.errors : undefined
}

const ignored = new WeakSet<object>()

/** For an error that would tell the user nothing new; whoever waits for the request still sees it */
export function ignoreError(error: object) {
  ignored.add(error)
}

/** Vue calls this for every error that no component has handled (see main.ts) */
export function showError(error: unknown) {
  if (isAxiosError(error)) {
    if (!ignored.has(error)) ElMessage.error(errorText(error))
  } else console.error(error)
}
