import { describe, expect, it } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import type { StudentAdmission } from '@/api/studentAdmissions'
import type { StudentApplication } from '@/api/studentApplications'
import type { TeacherApplications } from '@/api/teacherApplications'
import { fakeServer, openApp, problem, type FakeResponse } from '@/__tests__/testApp'

const batch = (id: number, name: string, stage: object | null, stageEndAt: string | null) => ({
  id,
  name,
  status: stage ? 'IN_PROGRESS' : 'CLOSED',
  createdAt: '2026-12-20T16:30:00Z',
  currentStage: stage,
  stageEndAt,
})

const BATCHES = [
  batch(3, '2028 届', { roundNo: 1, stage: 'FILLING' }, '2099-01-03T16:30:00Z'),
  batch(2, '2027 届', { roundNo: null, stage: 'TOPIC_REVIEW' }, null),
  batch(1, '2026 届', null, null),
]

const applications = (total: number, open: boolean): TeacherApplications => ({
  round: { roundNo: 1, stage: 'PROCESSING_1', stageEndAt: null, processedRank: 1, open },
  quota: 3,
  quotaOccupied: 0,
  topics: [],
  applications: { items: [], total },
})

async function openHome(role: 'TEACHER' | 'STUDENT', batches: FakeResponse) {
  fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'user', role } }),
    'GET /api/batches': () => batches,
    'GET /api/teacher/applications': () => ({ status: 200, body: applications(0, false) }),
    'GET /api/student/admissions': () => ({ status: 200, body: [] }),
    'GET /api/student/applications': () => ({
      status: 200,
      body: { round: null, applications: [] },
    }),
  })
  return openApp(`/${role.toLowerCase()}`)
}

describe('首页', () => {
  it('显示当前用户和角色，列出批次的当前阶段和截止时间，不显示代码，时间按 Asia/Shanghai 显示', async () => {
    const page = await openHome('TEACHER', { status: 200, body: BATCHES })

    expect(page.get('header').text()).toContain('user（教师）')
    expect(
      page.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text())),
    ).toEqual([
      ['2028 届', '第 1 轮填报', '2099-01-04 00:30（北京时间）截止'],
      ['2027 届', '出题与审核期', '—'],
      ['2026 届', '已结束', '—'],
    ])
  })

  it.each([
    ['TEACHER', '/teacher/batches/3/topics'],
    ['STUDENT', '/student/batches/3/topics'],
  ] as const)('角色为 %s 时，批次链接到本角色的题目页面', async (role, href) => {
    const page = await openHome(role, { status: 200, body: BATCHES })

    expect(page.get('tbody a').attributes('href')).toBe(href)
  })

  it.each([
    ['TEACHER', '分配名额后'],
    ['STUDENT', '参与名单后'],
  ] as const)('角色为 %s 且没有批次时，说明什么时候会有', async (role, reason) => {
    const page = await openHome(role, { status: 200, body: [] })

    expect(page.get('main').text()).toContain('暂无批次')
    expect(page.get('main').text()).toContain(reason)
  })

  it('批次加载失败时提示原因，不显示“暂无批次”', async () => {
    const page = await openHome('TEACHER', problem(500, 'INTERNAL_ERROR'))

    expect(page.text()).toContain('操作失败，请稍后重试（追踪号：trace-1）')
    expect(page.get('main').text()).toBe('批次')
  })

  it('批次和待办一起出现，已显示的批次不会被待办挤开；待办加载失败时仍列出批次', async () => {
    let respond!: (response: FakeResponse) => void
    fakeServer({
      'GET /api/auth/me': () => ({ status: 200, body: { username: 'user', role: 'TEACHER' } }),
      'GET /api/batches': () => ({ status: 200, body: BATCHES.slice(0, 1) }),
      'GET /api/teacher/applications': () => new Promise((resolve) => (respond = resolve)),
    })
    const page = await openApp('/teacher')
    expect(page.find('tbody tr').exists()).toBe(false)

    respond(problem(500, 'INTERNAL_ERROR'))
    await flushPromises()

    expect(page.text()).toContain('操作失败，请稍后重试')
    expect(page.get('tbody tr').text()).toContain('2028 届')
  })
})

const admission = (fields: Partial<StudentAdmission> = {}): StudentAdmission => ({
  id: 3,
  topicId: 5,
  topicTitle: '选题系统',
  teacherName: '李老师',
  teacherContact: null,
  source: 'DUAL_SELECTION',
  roundNo: 1,
  status: 'PENDING',
  createdAt: '2027-03-01T01:00:00Z',
  decidedAt: null,
  confirmStartAt: '2027-03-08T01:00:00Z',
  confirmEndAt: '2027-03-10T04:00:00Z',
  unavailableReason: null,
  ...fields,
})

const returned = (fields: Partial<StudentApplication> = {}): StudentApplication => ({
  id: 4,
  roundNo: 1,
  topicId: 6,
  topicTitle: '编译器',
  teacherName: '李老师',
  preferenceRank: 1,
  status: 'RETURNED',
  reasonCode: 'TEACHER',
  reasonText: '<i>人数</i>已满',
  applyReason: null,
  submittedAt: '2027-03-01T01:00:00Z',
  ...fields,
})

/** The to-dos on the page with their links, and which of them stand out */
async function openToDos(role: 'STUDENT' | 'TEACHER', bodies: Record<string, unknown>) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role } }),
    'GET /api/batches': () => ({
      status: 200,
      body: [
        batch(8, '2028 届', null, null),
        batch(7, '2027 届', { roundNo: 1, stage: 'CONFIRMING' }, null),
      ],
    }),
    ...Object.fromEntries(
      Object.entries(bodies).map(([request, body]) => [request, () => ({ status: 200, body })]),
    ),
  })
  const page = await openApp('/')
  const toDos = page
    .findAll('main li a')
    .map((link) => [
      link.text(),
      link.attributes('href'),
      link.classes('open') ? '现在可以处理' : '',
    ])
  return { toDos, requests }
}

const student = (admissions: StudentAdmission[], applications: StudentApplication[]) =>
  openToDos('STUDENT', {
    'GET /api/student/admissions': admissions,
    'GET /api/student/applications': { round: null, applications },
  })

const teacher = (total: number, open: boolean) =>
  openToDos('TEACHER', { 'GET /api/teacher/applications': applications(total, open) })

describe('待办', () => {
  it('学生有待确认的录取时，列出题目和确认截止时间（AC-78 ①）', async () => {
    const { toDos } = await student([admission()], [returned()])

    expect(toDos).toEqual([
      [
        '2027 届 题目“选题系统”的录取待确认。请在 2027-03-10 12:00（北京时间）前确认，逾期未确认的录取会被取消',
        '/student/batches/7/admissions',
        '现在可以处理',
      ],
    ])
  })

  it('学生的志愿被教师退回时，列出题目和理由，超时退回的不列出（AC-78 ③）', async () => {
    const { toDos } = await student(
      [admission({ status: 'CANCELLED', unavailableReason: 'INVALID_STATE_TRANSITION' })],
      [
        returned(),
        returned({ id: 8, topicTitle: '数据库', reasonText: null }),
        returned({ id: 9, topicTitle: '操作系统', reasonCode: 'PHASE_TIMEOUT', reasonText: null }),
      ],
    )

    expect(toDos).toEqual([
      ['2027 届 题目“编译器”被教师退回：<i>人数</i>已满', '/student/batches/7/applications', ''],
      ['2027 届 题目“数据库”被教师退回', '/student/batches/7/applications', ''],
    ])
  })

  it('学生的录取已生效时没有待办', async () => {
    const { toDos } = await student([admission({ status: 'EFFECTIVE' })], [returned()])

    expect(toDos).toEqual([])
  })

  it('教师看到本段待处理的申请数，时间已过时说明已截止（AC-78 ②）', async () => {
    const { toDos, requests } = await teacher(3, true)
    expect(toDos).toEqual([
      ['2027 届 本段有 3 份申请待处理', '/teacher/batches/7/applications', '现在可以处理'],
    ])
    expect(requests.at(-1)!.url).toContain('batchId=7&decidableOnly=true')

    expect((await teacher(2, false)).toDos).toEqual([
      ['2027 届 本段已截止，有 2 份申请没有处理', '/teacher/batches/7/applications', ''],
    ])
    expect((await teacher(0, true)).toDos).toEqual([])
  })
})
