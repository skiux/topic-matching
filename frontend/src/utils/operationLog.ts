import type { Role } from '@/api/auth'
import type { RoundSettings, StageRef, StageWindow } from '@/api/batches'
import type { Major } from '@/api/majors'
import type { OperationLog } from '@/api/operationLogs'
import { stageName } from '@/utils/batch'
import { ROLE_NAMES } from '@/utils/role'
import { REASONS } from '@/utils/selection'
import {
  ADMISSION_STATUSES,
  APPLICATION_STATUSES,
  BATCH_STATUSES,
  MATCH_STATUSES,
  RUN_STATUSES,
  TOPIC_STATUSES,
  type Status,
} from '@/utils/status'
import { formatTime } from '@/utils/time'

const ACTION_NAMES: Record<OperationLog['action'], string> = {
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

const ENTITY_NAMES: Record<OperationLog['entityType'], string> = {
  BATCH: '批次',
  TEACHER_QUOTA: '教师名额',
  TOPIC: '题目',
  MAJOR_QUOTA: '专业配额',
  APPLICATION_LIMIT: '选报上限',
  ROUND: '轮次',
  APPLICATION: '志愿',
  ADMISSION: '录取',
  ALLOCATION_RUN: '调剂方案',
  PUBLICATION: '公示',
  ACCOUNT: '账号',
  STUDENT: '学生',
  PARTICIPANT: '参与学生',
}

/** What the backend writes into `before` and `after`, and into the objects in them */
const FIELD_NAMES: Record<string, string> = {
  status: '状态',
  stage: '阶段',
  stages: '时间窗',
  rounds: '轮次设置',
  student: '学生',
  application: '志愿',
  order: '志愿顺序',
  majorId: '专业',
  capacity: '容量',
  calculated: '计算配额',
  override: '覆盖值',
  applicationLimit: '每题选报上限',
  role: '角色',
  enabled: '启用',
  exclusionConfirmed: '已确认曾被退回或拒绝',

  freePlaces: '可录名额',
  unmatched: '未匹配的学生',
  shortMajors: '名额不足的专业',
  renumberedApplications: '重新编号的志愿',
  returnedApplications: '退回的志愿',
  cancelledAdmissions: '取消的录取',

  runNo: '冻结次数',
  poolSize: '调剂池人数',
  inputSha256: '输入数据的摘要',
  snapshotSha256: '快照的摘要',
  preferences: '志愿命中',
  random: '随机分配',
  unassigned: '未分配',
  cancelledPreferences: '撤销的志愿',

  versionNo: '版本',
  admissions: '录取人数',
  matched: '已匹配',
  unresolved: '未解决',

  inputDifference: '与上次冻结的差异',
  mismatch: '与快照的差异',
  batchSeed: '种子',
  input: '输入数据',
  added: '增加',
  removed: '减少',
  changed: '改变',
  before: '原来',
  after: '现在',
  studentId: '学生编号',
  teacherId: '教师编号',
  topicId: '题目编号',
  applicationId: '志愿编号',
  rank: '志愿序号',
  remaining: '余量',
  preferenceLimit: '志愿个数上限',
  defaultApplicationLimit: '每题默认选报上限',
}

/** The parts of the input of an allocation, in the differences only */
const INPUT_NAMES: Record<string, string> = {
  rules: '规则',
  students: '学生',
  preferences: '志愿',
  topics: '题目',
  majorQuotas: '专业配额',
  teachers: '教师',
  exclusions: '不能再报的题目',
}

/** The codes of the field `status` depend on what has been changed */
const STATUSES: Partial<Record<OperationLog['entityType'], Record<string, Status>>> = {
  BATCH: BATCH_STATUSES,
  TOPIC: TOPIC_STATUSES,
  APPLICATION: APPLICATION_STATUSES,
  ADMISSION: ADMISSION_STATUSES,
  ALLOCATION_RUN: RUN_STATUSES,
  PARTICIPANT: MATCH_STATUSES,
}

/** With seconds, because many changes can be made within a minute */
export function exactTime(instant: string): string {
  return formatTime(instant, 'YYYY-MM-DD HH:mm:ss')
}

/** A code that is not known here, because the page is older than the server, stands for itself */
export const actionName = (action: OperationLog['action']) => ACTION_NAMES[action] ?? action

/** For example 教师名额：陈明（编号 5） or 录取（编号 12） */
export function entityText({ entityType, entityId, entityName }: OperationLog): string {
  const name = ENTITY_NAMES[entityType] ?? entityType
  return `${name}${entityName ? `：${entityName}` : ''}（编号 ${entityId}）`
}

function fieldName(key: string, value: unknown): string {
  return (typeof value === 'object' && INPUT_NAMES[key]) || (FIELD_NAMES[key] ?? key)
}

/** A value that is new or the same stands alone */
function change(before: string | undefined, after = '—'): string {
  return before === undefined || before === after ? after : `${before} → ${after}`
}

/**
 * For example { name: '状态', text: '已提交 → 已录取，待确认' }. The text has a line for each item that has changed
 * in the time windows, the settings of the rounds and the differences between two inputs of an allocation.
 */
export function changesOf(
  { entityType, before, after }: OperationLog,
  majors: Major[],
): { name: string; text: string }[] {
  function valueText(key: string, value: unknown): string {
    if (value == null) return '—'
    if (typeof value === 'boolean') return value ? '是' : '否'
    if (key === 'stage') {
      return stageName((typeof value === 'object' ? value : { stage: value }) as StageRef)
    }
    if (Array.isArray(value)) {
      if (!value.length) return '无'
      const separator = typeof value[0] === 'object' ? '；' : '、'
      return value.map((item) => valueText(key, item)).join(separator)
    }
    if (typeof value === 'object') {
      const fields = Object.entries(value)
      return fields
        .map(([name, field]) => `${fieldName(name, field)} ${valueText(name, field)}`)
        .join('，')
    }
    if (key === 'majorId') return majors.find(({ id }) => id === value)?.name ?? `${value}`
    if (key === 'role') return ROLE_NAMES[value as Role]
    const statuses = {
      status: STATUSES[entityType],
      student: MATCH_STATUSES,
      application: APPLICATION_STATUSES,
    }
    const names: Record<string, Status> | undefined = statuses[key as keyof typeof statuses]
    return names?.[`${value}`]?.text ?? `${value}`
  }

  /** By their names; undefined if the value has no items to be compared one by one */
  function itemsOf(key: string, value: unknown): Record<string, string> | undefined {
    if (!value) return undefined
    let items: [string, string][]
    if (key === 'stages') {
      items = (value as StageWindow[]).flatMap((window) => [
        [`${stageName(window)}开始`, exactTime(window.startAt)],
        [`${stageName(window)}结束`, exactTime(window.endAt)],
      ])
    } else if (key === 'rounds') {
      // The allocation round is the last one and moves when another round is added
      items = (value as RoundSettings[]).flatMap((settings, i, { length }) =>
        Object.entries(settings).map(([name, limit]): [string, string] => [
          `${i < length - 1 ? `第 ${i + 1} 轮` : '调剂轮'}${fieldName(name, limit)}`,
          valueText(name, limit),
        ]),
      )
    } else if (key === 'inputDifference' || key === 'mismatch') {
      items = Object.entries(value).map(([name, part]) => [
        fieldName(name, part),
        valueText(name, part),
      ])
    } else return undefined
    return Object.fromEntries(items)
  }

  return Object.keys({ ...after, ...before }).map((key) => {
    const [old, present] = [before?.[key], after?.[key]]
    const name =
      entityType === 'TEACHER_QUOTA' && key === 'capacity' ? '名额' : fieldName(key, old ?? present)
    const [oldItems, items] = [itemsOf(key, old), itemsOf(key, present)]
    if (!oldItems && !items) {
      const text = (value: unknown) => (value === undefined ? undefined : valueText(key, value))
      return { name, text: change(text(old), text(present)) }
    }
    const lines = Object.keys({ ...items, ...oldItems })
      .filter((item) => oldItems?.[item] !== items?.[item])
      .map((item) => `${item}：${change(oldItems?.[item], items?.[item])}`)
    return { name, text: lines.join('\n') || '没有变化' }
  })
}

/** For example 教师退回：与研究方向不符 */
export function reasonText({ reasonCode, reason }: OperationLog): string {
  const names: Record<string, string> = {
    ...REASONS,
    ALLOCATION_SNAPSHOT_MISMATCH: '数据与快照不一致',
  }
  return [reasonCode && (names[reasonCode] ?? reasonCode), reason].filter(Boolean).join('：')
}
