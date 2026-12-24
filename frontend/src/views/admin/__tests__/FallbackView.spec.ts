import { describe, expect, it } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import {
  button,
  choose,
  click,
  fakeServer,
  field,
  openApp,
  problem,
  type FakeResponse,
} from '@/__tests__/testApp'
import type { Admission, AssignableTopic } from '@/api/admissions'
import type { BatchDetails, Round, StageRef } from '@/api/batches'
import type { Participant } from '@/api/participants'
import type { components } from '@/api/schema'
import { draft, inFirstRound, started } from './batchData'

type Page = DOMWrapper<Element>

const PATH = '/api/admin/batches/7'

/** The only dual selection round is over, the allocation round is in the given stage */
function inAllocation(stage: StageRef['stage'], status: Round['status'] = 'IN_PROGRESS') {
  const batch = inFirstRound('CLOSED')
  Object.assign(batch.rounds[0]!, { status: 'CLOSED' })
  Object.assign(batch.rounds[1]!, { status, stage })
  return { ...batch, currentStage: { roundNo: 2, stage } }
}
const allocated = () => inAllocation('COMMITTED', 'CLOSED')

const student = (fields: Partial<Participant> = {}): Participant => ({
  studentId: 1,
  studentNo: '2023001',
  name: '张三',
  className: '软工 1 班',
  major: { id: 1, name: '软件工程' },
  presentMajor: null,
  matchStatus: 'MANUAL',
  ...fields,
})

const topic = (fields: Partial<AssignableTopic> = {}): AssignableTopic => ({
  id: 5,
  title: '<b>图像检索</b>',
  teacherName: '王老师',
  topicPlaces: 2,
  majorPlaces: 1,
  teacherPlaces: 3,
  ruledOut: false,
  ...fields,
})

const admission = (fields: Partial<Admission> = {}): Admission => ({
  id: 9,
  studentId: 2,
  studentNo: '2023002',
  studentName: '李四',
  className: '软工 1 班',
  majorName: '软件工程',
  topicId: 6,
  topicTitle: '选题系统',
  teacherName: '李老师',
  source: 'DUAL_SELECTION',
  roundNo: 1,
  status: 'EFFECTIVE',
  createdAt: '2027-03-05T04:00:00Z',
  ...fields,
})

/** What the server returns after an assignment or a revocation */
const changed = (
  fields: Partial<components['schemas']['AdmissionResponse']>,
): components['schemas']['AdmissionResponse'] => ({
  id: 9,
  topicId: 5,
  applicationId: null,
  source: 'MANUAL',
  status: 'EFFECTIVE',
  createdAt: '2027-03-20T04:00:00Z',
  decidedAt: null,
  ...fields,
})

/** What the server has; the answers to the writes can change it */
interface Data {
  batch: BatchDetails
  students: Participant[]
  topics: AssignableTopic[]
  admissions: Admission[]
}
const data = (fields: Partial<Data> = {}): Data => ({
  batch: allocated(),
  students: [student()],
  topics: [topic()],
  admissions: [admission()],
  ...fields,
})

async function openFallback(
  present: Data,
  writes: Record<string, () => FakeResponse | Promise<FakeResponse>> = {},
) {
  const list = (items: unknown[]) => ({ status: 200, body: { items, total: 45 } })
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    [`GET ${PATH}`]: () => ({ status: 200, body: present.batch }),
    [`GET ${PATH}/participants`]: () => list(present.students),
    [`GET ${PATH}/participants/1/assignable-topics`]: () => list(present.topics),
    [`GET ${PATH}/admissions`]: () => list(present.admissions),
    ...writes,
  })
  const page = await openApp('/admin/batches/7/fallback')
  return {
    page,
    lists: (name: string) =>
      requests.map(({ url }) => url).filter((url) => url.startsWith(`${PATH}/${name}?`)),
    writes: () =>
      requests
        .filter(({ method }) => method !== 'GET')
        .map(({ url, body }) => ({ url, body: JSON.parse(body!) })),
  }
}

const main = (page: Page) => page.get('main').text()
const dialogs = (page: Page) => page.findAll('[role="dialog"]')
/** The one on top */
const dialog = (page: Page) => dialogs(page).at(-1)!
const cells = (table: Pick<Page, 'findAll'>) =>
  table.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text()))
/** The last table of the page */
const admissionRows = (page: Page) => cells(page.findAll('main .el-table').at(-1)!)

/** Fills in the reason of the dialog on top and sends it */
async function submit(page: Page, reason: string, text = '提交') {
  await field(dialog(page), '原因').setValue(reason)
  await click(button(dialog(page), text))
}

describe('指派题目', () => {
  const ASSIGN = `POST ${PATH}/manual-assignments`

  async function chooseTopic(page: Page) {
    await click(button(page, '指派题目'))
    await click(button(dialog(page), '选择'))
  }

  it('调剂结束后为待指派的学生选择题目，须填写原因，之后重新加载（AC-69 ①）', async () => {
    const present = data()
    const { page, lists, writes } = await openFallback(present, {
      [ASSIGN]: () => {
        present.students = []
        present.admissions = [admission({ source: 'MANUAL', roundNo: null })]
        return { status: 201, body: changed({ source: 'MANUAL' }) }
      },
    })
    expect(main(page)).toContain('待指派的学生')
    expect(cells(page.get('.el-table'))[0]!.slice(0, 4)).toEqual([
      '2023001',
      '张三',
      '软件工程',
      '软工 1 班',
    ])
    expect(page.get('tbody a').attributes('href')).toBe('/admin/batches/7/logs?studentNo=2023001')

    await chooseTopic(page)
    expect(dialog(page).text()).toContain('2023001 张三')
    expect(dialog(page).text()).toContain('题目“<b>图像检索</b>”（王老师）')
    await click(button(dialog(page), '提交'))
    expect(writes()).toEqual([])
    expect(field(dialog(page), '原因').attributes('maxlength')).toBe('500')
    await submit(page, '本人同意')

    expect(writes()).toEqual([
      {
        url: `${PATH}/manual-assignments`,
        body: { studentId: 1, topicId: 5, reason: '本人同意', exclusionConfirmed: false },
      },
    ])
    expect(dialogs(page)).toHaveLength(0)
    expect(lists('participants')).toEqual(
      Array(2).fill(`${PATH}/participants?matchStatus=MANUAL&page=1&size=20`),
    )
    expect(main(page)).toContain('没有符合条件的学生')
    expect(admissionRows(page)[0]![6]).toBe('人工')
  })

  it('出题与审核期为未匹配的学生预分配，不能在这里标记排除（AC-77）', async () => {
    const present = data({
      batch: started(),
      students: [student({ matchStatus: 'UNMATCHED' })],
      admissions: [],
    })
    const { page, lists, writes } = await openFallback(present, {
      [ASSIGN]: () => {
        present.admissions = [admission({ source: 'PRE_ASSIGNED', roundNo: null })]
        return { status: 201, body: changed({ source: 'PRE_ASSIGNED' }) }
      },
    })
    expect(main(page)).toContain('预分配')
    expect(main(page)).toContain('指派后立即生效，不参加填报')
    expect(lists('participants')[0]).toContain('matchStatus=UNMATCHED')
    expect(cells(page.get('.el-table'))[0]!.at(-1)).toMatch(/^指派题目\s*流水$/)

    await chooseTopic(page)
    await submit(page, '竞赛预选')

    expect(writes()).toHaveLength(1)
    expect(admissionRows(page)[0]![6]).toBe('人工（预分配）')
  })

  it.each([
    ['双选轮的填报阶段', inFirstRound('FILLING')],
    ['双选轮关闭后', inFirstRound('CLOSED')],
    ['调剂冻结期间', inAllocation('FROZEN')],
  ])('%s不能指派，说明何时可以（AC-69 ②）', async (_, batch) => {
    const { page, lists } = await openFallback(data({ batch }))

    expect(main(page)).toContain('双选和调剂进行中不能指派。调剂结束后')
    expect(main(page)).not.toContain('指派题目')
    expect(lists('participants')).toEqual([])
  })

  it('批次启动前说明何时可以指派', async () => {
    const { page } = await openFallback(data({ batch: draft(), admissions: [] }))

    expect(main(page)).toContain('批次启动后才能指派题目')
  })

  it('有一层没有余量的题目不能选择，说明是哪一层，以及在哪里调增（AC-69 ①）', async () => {
    const { page } = await openFallback(
      data({
        topics: [topic(), topic({ topicPlaces: 0 }), topic({ majorPlaces: 0, teacherPlaces: 0 })],
      }),
    )

    await click(button(page, '指派题目'))

    expect(cells(dialog(page)).map((row) => row.slice(2, 6))).toEqual([
      ['2', '1', '3', ''],
      ['0', '1', '3', '题目已满'],
      ['2', '0', '0', '本专业、教师已满'],
    ])
    const buttons = dialog(page).findAll<HTMLButtonElement>('tbody button')
    expect(buttons.map(({ element }) => element.disabled)).toEqual([false, true, true])
    expect(dialog(page).text()).toMatch(/“名额与供需”页面调增教师名额，在“题目”页面调增/)
  })

  it('教师退回过或学生拒绝过的题目，确认已知悉后才能提交（AC-69 ⑤）', async () => {
    const { page, writes } = await openFallback(data({ topics: [topic({ ruledOut: true })] }), {
      [ASSIGN]: () => ({ status: 201, body: changed({}) }),
    })
    const warning = '教师退回过该生的志愿，或该生拒绝过这道题'

    await click(button(page, '指派题目'))
    expect(cells(dialog(page))[0]![5]).toBe(warning)
    await click(button(dialog(page), '选择'))
    expect(dialog(page).text()).toContain(warning)
    expect(button(dialog(page), '提交').element.disabled).toBe(true)
    await dialog(page).get('input[type="checkbox"]').setValue()
    await click(button(dialog(page), '取消'))
    await click(button(dialog(page), '选择'))
    expect(button(dialog(page), '提交').element.disabled).toBe(true)
    await dialog(page).get('input[type="checkbox"]').setValue()
    await submit(page, '双方协商一致')

    expect(writes().map(({ body }) => body)).toEqual([
      { studentId: 1, topicId: 5, reason: '双方协商一致', exclusionConfirmed: true },
    ])
  })

  it('题目在此期间录满时（409）显示原因，回到重新加载的题目列表（AC-69）', async () => {
    const present = data()
    const detail = '该题目已录满'
    const { page, lists } = await openFallback(present, {
      [ASSIGN]: () => {
        present.topics = [topic({ topicPlaces: 0 })]
        return problem(409, 'TOPIC_QUOTA_EXHAUSTED', { title: detail, detail })
      },
    })

    await chooseTopic(page)
    await submit(page, '本人同意')

    expect(page.get('.el-message').text()).toContain(detail)
    expect(dialogs(page)).toHaveLength(1)
    expect(cells(dialog(page))[0]![5]).toBe('题目已满')
    expect(lists('participants')).toHaveLength(2)
  })

  it('提交时第一轮填报已经开始（409），显示原因，之后不能再指派（AC-69 ②）', async () => {
    const present = data({ batch: started() })
    const detail = '只能在第一轮填报开始前，或调剂结束后指派'
    const { page } = await openFallback(present, {
      [ASSIGN]: () => {
        present.batch = inFirstRound('FILLING')
        return problem(409, 'STAGE_CLOSED', { detail })
      },
    })

    await chooseTopic(page)
    await submit(page, '竞赛预选')

    expect(page.get('.el-message').text()).toContain(detail)
    expect(dialogs(page)).toHaveLength(0)
    expect(main(page)).toContain('双选和调剂进行中不能指派')
  })

  it('等待响应时再次点击不重复提交', async () => {
    let answer!: (response: FakeResponse) => void
    const { page, writes } = await openFallback(data(), {
      [ASSIGN]: () => new Promise<FakeResponse>((resolve) => (answer = resolve)),
    })

    await chooseTopic(page)
    await submit(page, '本人同意')
    await click(button(dialog(page), '提交'))
    answer({ status: 201, body: changed({}) })
    await flushPromises()

    expect(writes()).toHaveLength(1)
    expect(dialogs(page)).toHaveLength(0)
  })

  it('学生和题目都可以按关键字查询，在服务端分页', async () => {
    const { page, lists } = await openFallback(data())

    await field(page, '学号或姓名包含').setValue(' 2023 ')
    await click(button(page, '查询'))
    await click(page.get('.el-pagination .btn-next'))
    await click(button(page, '指派题目'))
    await field(dialog(page), '题目名称或教师姓名包含').setValue(' web ')
    await click(button(dialog(page), '查询'))
    await click(dialog(page).get('.el-pagination .btn-next'))

    expect(lists('participants').slice(1)).toEqual([
      `${PATH}/participants?matchStatus=MANUAL&keyword=2023&page=1&size=20`,
      `${PATH}/participants?matchStatus=MANUAL&keyword=2023&page=2&size=20`,
    ])
    expect(lists('participants/1/assignable-topics').slice(1)).toEqual([
      `${PATH}/participants/1/assignable-topics?keyword=web&page=1&size=20`,
      `${PATH}/participants/1/assignable-topics?keyword=web&page=2&size=20`,
    ])
  })
})

it('处理完一名学生后，焦点不会落在下一名学生的按钮上', async () => {
  const present = data({ students: [student(), student({ studentId: 2, studentNo: '2023002' })] })
  const { page } = await openFallback(present, {
    [`POST ${PATH}/participants/1/exclude`]: () => {
      present.students.shift()
      return { status: 200, body: student({ matchStatus: 'EXCLUDED' }) }
    },
  })
  const exclude = button(page, '标记排除')

  exclude.element.focus()
  await click(exclude)
  await submit(page, '休学', '确认排除')

  expect(page.get('main tbody tr').text()).toContain('2023002')
  expect(document.activeElement?.closest('tbody')).toBeFalsy()
})

it('待指派的学生不再参加时标记排除（AC-71）', async () => {
  const present = data()
  const { page, writes } = await openFallback(present, {
    [`POST ${PATH}/participants/1/exclude`]: () => {
      present.students = []
      return { status: 200, body: student({ matchStatus: 'EXCLUDED' }) }
    },
  })

  await click(button(page, '标记排除'))
  await submit(page, '休学', '确认排除')

  expect(writes()).toEqual([{ url: `${PATH}/participants/1/exclude`, body: { reason: '休学' } }])
  expect(main(page)).toContain('没有符合条件的学生')
})

describe('本批次的录取', () => {
  const REVOKE = 'POST /api/admin/admissions/9/revoke'

  it('列出学生、题目、来源和状态，按关键字和来源筛选，在服务端分页', async () => {
    const { page, lists } = await openFallback(
      data({
        batch: inFirstRound('CONFIRMING'),
        admissions: [
          admission({ status: 'PENDING' }),
          admission({ id: 10, source: 'PRE_ASSIGNED', roundNo: null }),
        ],
      }),
    )
    const person = ['2023002', '李四', '软件工程', '软工 1 班', '选题系统', '李老师']
    expect(admissionRows(page)).toEqual([
      [...person, '第 1 轮双选', '待确认', '解除'],
      [...person, '人工（预分配）', '已生效', '解除'],
    ])
    expect(page.findAll('tbody .el-tag').map((tag) => tag.attributes('title'))).toEqual([
      'PENDING',
      'EFFECTIVE',
    ])

    await field(page, '学号、姓名、题目或教师包含').setValue(' 选题 ')
    await choose(page, '来源', '调剂（随机分配）')
    await click(button(page, '查询'))
    await click(page.get('.el-pagination .btn-next'))

    const filter = `keyword=${encodeURIComponent('选题')}&source=ALLOCATION_RANDOM`
    expect(lists('admissions').slice(1)).toEqual([
      `${PATH}/admissions?${filter}&page=1&size=20`,
      `${PATH}/admissions?${filter}&page=2&size=20`,
    ])
  })

  it('解除须填写原因，调剂结束后学生转为待指派（AC-70 ②）', async () => {
    const present = data({ students: [] })
    const { page, writes } = await openFallback(present, {
      [REVOKE]: () => {
        present.students = [student({ studentNo: '2023002', name: '李四' })]
        present.admissions = []
        return { status: 200, body: changed({ status: 'REVOKED' }) }
      },
    })

    await click(button(page, '解除'))
    expect(dialog(page).text()).toContain('2023002 李四')
    expect(dialog(page).text()).toContain('解除后释放名额，学生转为待指派')
    await click(button(dialog(page), '确认解除'))
    expect(writes()).toEqual([])
    await submit(page, '师生协商解除', '确认解除')

    expect(writes()).toEqual([
      { url: '/api/admin/admissions/9/revoke', body: { reason: '师生协商解除' } },
    ])
    expect(dialogs(page)).toHaveLength(0)
    expect(cells(page.get('.el-table'))[0]![0]).toBe('2023002')
    expect(main(page)).toContain('没有符合条件的录取')
  })

  it('调剂结束前解除时，说明学生变为未匹配，其他志愿不恢复（AC-70 ①）', async () => {
    const { page } = await openFallback(data({ batch: inFirstRound('PROCESSING_1') }))

    await click(button(page, '解除'))

    expect(dialog(page).text()).toContain(
      '学生变为未匹配，因录取而取消的其他志愿不恢复；之后仍可以报这道题目',
    )
  })

  it('打开对话框后调剂被冻结时（409）显示原因，重新加载后不能再解除（AC-66）', async () => {
    const present = data({ batch: inAllocation('PREF_CLOSED') })
    const detail = '调剂已冻结，提交或作废方案后才能进行此操作'
    const { page } = await openFallback(present, {
      [REVOKE]: () => {
        present.batch = inAllocation('FROZEN')
        return problem(409, 'ALLOCATION_FROZEN', { title: detail, detail })
      },
    })
    expect(main(page)).not.toContain('调剂冻结期间不能修改')

    await click(button(page, '解除'))
    await submit(page, '师生协商解除', '确认解除')

    expect(page.get('.el-message').text()).toContain(detail)
    expect(dialogs(page)).toHaveLength(0)
    expect(main(page)).toContain('调剂冻结期间不能修改')
    expect(button(page, '解除').element.disabled).toBe(true)
  })

  it('批次结束后只能查看，并说明原因', async () => {
    const batch: BatchDetails = { ...allocated(), status: 'CLOSED', currentStage: null }
    const { page } = await openFallback(data({ batch, students: [] }))

    expect(main(page)).toContain('批次已结束，不能再修改')
    expect(button(page, '解除').element.disabled).toBe(true)
  })
})
