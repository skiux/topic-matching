import type { OperationLog } from '@/api/operationLogs'
import { REASONS } from '@/utils/selection'
import { formatTime } from '@/utils/time'

export const ACTION_NAMES: Record<OperationLog['action'], string> = {
  CREATE_BATCH: '创建批次',
  UPDATE_ROUNDS: '修改轮次设置',
  START_BATCH: '启动批次',
  ADVANCE_STAGE: '推进阶段',
  EXTEND_STAGE: '延长阶段',
  CLOSE_BATCH: '结束批次',
  CREATE_TOPIC: '新增题目',
  UPDATE_TOPIC: '修改题目',
  SUBMIT_TOPIC: '提交审核',
  REVIEW_TOPIC: '审核题目',
  WITHDRAW_TOPIC: '撤下题目',
  UPDATE_TEACHER_QUOTA: '修改教师名额',
  UPDATE_TOPIC_CAPACITY: '修改题目容量',
  OVERRIDE_MAJOR_QUOTA: '覆盖专业配额',
  UPDATE_APPLICATION_LIMIT: '修改选报上限',
  SUBMIT_APPLICATION: '提交志愿',
  WITHDRAW_APPLICATION: '撤回志愿',
  REORDER_APPLICATIONS: '调整志愿顺序',
  RETURN_APPLICATION: '退回志愿',
  CANCEL_APPLICATION: '撤销志愿',
  ADMIT: '录取',
  CONFIRM_ADMISSION: '确认录取',
  DECLINE_ADMISSION: '拒绝录取',
  CANCEL_ADMISSION: '取消录取',
  REVOKE_ADMISSION: '解除录取',
  ALLOCATE: '调剂录取',
  ASSIGN_MANUALLY: '人工指派',
  FREEZE_ALLOCATION: '冻结调剂',
  COMMIT_ALLOCATION: '提交调剂',
  VOID_ALLOCATION: '作废调剂',
  PUBLISH_RESULTS: '发布公示',
  EXPORT_RESULTS: '导出结果',
  CREATE_ACCOUNT: '新建账号',
  RESET_PASSWORD: '重置密码',
  DISABLE_ACCOUNT: '停用账号',
  CORRECT_STUDENT_MAJOR: '更正人员的专业',
  ADD_PARTICIPANT: '加入参与名单',
  REMOVE_PARTICIPANT: '移出参与名单',
  CORRECT_PARTICIPANT_MAJOR: '更正名单中的专业',
  EXCLUDE_PARTICIPANT: '排除学生',
  READMIT_PARTICIPANT: '取消排除',
}

/** With seconds, because many changes can be made within a minute */
export function exactTime(instant: string): string {
  return formatTime(instant, 'YYYY-MM-DD HH:mm:ss')
}

/** The codes, ids and numbers as they are, in JSON without its quotes; only times are formatted */
function valueText(value: unknown): string {
  if (value === undefined) return '—'
  return JSON.stringify(value, null, 2)
    .replaceAll('"', '')
    .replace(/\d{4}-\d\d-\d\dT[\d:.]+Z/g, exactTime)
}

/** For example { key: 'status', text: 'SUBMITTED → ADMITTED' }; a value that is new or the same stands alone */
export function changesOf({ before, after }: OperationLog): { key: string; text: string }[] {
  return Object.keys({ ...after, ...before }).map((key) => {
    const [old, present] = [valueText(before?.[key]), valueText(after?.[key])]
    return { key, text: old === '—' || old === present ? present : `${old} → ${present}` }
  })
}

/** For example 教师退回：与研究方向不符 */
export function reasonText({ reasonCode, reason }: OperationLog): string {
  const names: Record<string, string> = REASONS
  return [reasonCode && (names[reasonCode] ?? reasonCode), reason].filter(Boolean).join('：')
}
