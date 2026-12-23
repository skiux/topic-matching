import { describe, expect, it } from 'vitest'
import type { DOMWrapper } from '@vue/test-utils'
import type { components } from '@/api/schema'
import type { StudentAdmission } from '@/api/studentAdmissions'
import { button, click, fakeServer, openApp, problem } from '@/__tests__/testApp'

type Page = DOMWrapper<Element>

/** The teacher has admitted the student, who can answer now */
const pending = (fields: Partial<StudentAdmission> = {}): StudentAdmission => ({
  id: 8,
  topicId: 5,
  topicTitle: '选题系统',
  teacherName: '李老师',
  teacherContact: 'li@example.com',
  source: 'DUAL_SELECTION',
  roundNo: 1,
  status: 'PENDING',
  createdAt: '2027-03-11T01:00:00Z',
  decidedAt: null,
  confirmStartAt: '2027-03-16T04:00:00Z',
  confirmEndAt: '2027-03-18T04:00:00Z',
  unavailableReason: null,
  ...fields,
})

/** An admission that is not pending any more */
const decided = (
  status: StudentAdmission['status'],
  fields: Partial<StudentAdmission> = {},
): StudentAdmission =>
  pending({
    status,
    decidedAt: '2027-03-17T01:00:00Z',
    confirmStartAt: null,
    confirmEndAt: null,
    unavailableReason: 'INVALID_STATE_TRANSITION',
    ...fields,
  })

/** What the server returns after an answer */
const answered = (
  status: StudentAdmission['status'],
): components['schemas']['AdmissionResponse'] => ({
  id: 8,
  applicationId: 1,
  topicId: 5,
  source: 'DUAL_SELECTION',
  status,
  createdAt: '2027-03-11T01:00:00Z',
  decidedAt: '2027-03-17T01:00:00Z',
})

async function openAdmissions(
  get: () => StudentAdmission[],
  handlers: Parameters<typeof fakeServer>[0] = {},
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role: 'STUDENT' } }),
    'GET /api/student/admissions': () => ({ status: 200, body: get() }),
    ...handlers,
  })
  const page = await openApp('/student/batches/7/admissions')
  return {
    page,
    writes: () => requests.filter(({ method }) => method !== 'GET').map(({ url }) => url),
  }
}

const main = (page: Page) => page.get('main').text()
const cells = (page: Page) =>
  page.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text()))
const buttons = (page: Page) => page.findAll('main button').map((found) => found.text())

describe('录取结果', () => {
  it('列出全部录取的题目、教师、联系方式、来源和状态', async () => {
    const { page } = await openAdmissions(() => [
      decided('EFFECTIVE', { id: 3, source: 'MANUAL', roundNo: null, teacherContact: null }),
      decided('REVOKED', { id: 2, source: 'ALLOCATION_RANDOM', roundNo: 3 }),
      decided('CANCELLED', { id: 1 }),
    ])

    expect(cells(page)).toEqual([
      ['选题系统', '李老师', '—', '人工', '已生效'],
      ['选题系统', '李老师', 'li@example.com', '调剂', '已解除'],
      ['选题系统', '李老师', 'li@example.com', '第 1 轮双选', '已取消'],
    ])
    expect(page.get('tbody a').attributes('href')).toBe('/student/topics/5?batch=7')
    expect(main(page)).not.toContain('待确认')
  })

  it('没有录取时说明', async () => {
    const { page } = await openAdmissions(() => [])

    expect(main(page)).toContain('暂无录取结果')
  })

  it('确认阶段内显示截止时间，确认后录取生效（AC-13）', async () => {
    let present = pending()
    const { page, writes } = await openAdmissions(() => [present], {
      'POST /api/student/admissions/8/confirm': () => {
        present = decided('EFFECTIVE')
        return { status: 200, body: answered('EFFECTIVE') }
      },
    })
    expect(main(page)).toContain(
      '请在 2027-03-18 12:00（北京时间）前确认，逾期未确认的录取会被取消',
    )
    expect(cells(page)[0]!.at(-1)).toBe('待确认')

    await click(button(page, '确认录取'))
    expect(page.get('.el-message-box').text()).toContain('确认后录取生效，不能再拒绝')
    expect(writes()).toEqual([])
    await click(button(page, '确定'))

    expect(writes()).toEqual(['/api/student/admissions/8/confirm'])
    expect(cells(page)[0]!.at(-1)).toBe('已生效')
    expect(buttons(page)).toEqual([])
  })

  it('拒绝前说明后果，拒绝后录取取消（AC-62）', async () => {
    let present = pending()
    const { page, writes } = await openAdmissions(() => [present], {
      'POST /api/student/admissions/8/decline': () => {
        present = decided('CANCELLED')
        return { status: 200, body: answered('CANCELLED') }
      },
    })

    await click(button(page, '拒绝'))
    expect(page.get('.el-message-box').text()).toContain(
      '拒绝后名额会被释放，本批次内不能再选这道题目，您将参加下一轮双选或调剂',
    )
    expect(writes()).toEqual([])
    await click(button(page, '确定'))

    expect(writes()).toEqual(['/api/student/admissions/8/decline'])
    expect(cells(page)[0]!.at(-1)).toBe('已取消')
    expect(buttons(page)).toEqual([])
  })

  it.each([
    [
      'STAGE_CLOSED',
      '确认阶段开始后才能确认，计划 2027-03-16 12:00 至 2027-03-18 12:00（北京时间）',
    ],
    ['CONFIRM_EXPIRED', '确认时间已过，等待管理员结算'],
  ] as const)('因 %s 不能确认和拒绝时，说明“%s”（AC-13、AC-62）', async (reason, text) => {
    const { page } = await openAdmissions(() => [pending({ unavailableReason: reason })])

    expect(main(page)).toContain(text)
    expect(buttons(page)).toEqual([])
  })

  it.each([
    ['确认录取', 'confirm'],
    ['拒绝', 'decline'],
  ])('点击“%s”时已经截止（409），提示原因并刷新（AC-13、AC-62）', async (text, action) => {
    let present = pending()
    const { page } = await openAdmissions(() => [present], {
      [`POST /api/student/admissions/8/${action}`]: () => {
        present = pending({ unavailableReason: 'CONFIRM_EXPIRED' })
        return problem(409, 'CONFIRM_EXPIRED', { title: '确认时间已过', detail: '确认时间已过' })
      },
    })

    await click(button(page, text))
    await click(button(page, '确定'))

    expect(page.get('[role="alert"]').text()).toContain('确认时间已过')
    expect(main(page)).toContain('等待管理员结算')
    expect(buttons(page)).toEqual([])
  })
})
