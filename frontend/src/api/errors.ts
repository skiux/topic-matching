import { isAxiosError, type AxiosError } from 'axios'
import { ElMessage } from 'element-plus'
import type { components } from './schema'

/** The error body; a response of the proxy, such as 502, has none of its fields */
type Problem = Partial<components['schemas']['ProblemResponse']>

/**
 * Texts for the codes of SRS 9.5 that the server sends so far. INTERNAL_ERROR is left out because
 * its text needs the trace id.
 */
const TEXTS: Record<string, string> = {
  UNAUTHENTICATED: '登录已失效，请重新登录',
  ACCESS_DENIED: '没有权限执行此操作',
  VALIDATION_FAILED: '提交的内容不符合要求，请检查后重试',
  NOT_FOUND: '请求的内容不存在',
  STAGE_CLOSED: '当前阶段不允许此操作',
}

export function errorText(error: AxiosError<Problem | null>): string {
  if (!error.response) return '无法连接服务器，请检查网络后重试'
  const { code = '', traceId } = error.response.data ?? {}
  return TEXTS[code] ?? `操作失败，请稍后重试${traceId ? `（追踪号：${traceId}）` : ''}`
}

/** Vue calls this for every error that no component has handled (see main.ts) */
export function showError(error: unknown) {
  if (isAxiosError(error)) ElMessage.error(errorText(error))
  else console.error(error)
}
