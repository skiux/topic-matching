import { describe, expect, it } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import type { components } from '@/api/schema'
import type { TeacherApplication, TeacherApplications } from '@/api/teacherApplications'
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

type Page = DOMWrapper<Element>
type Schemas = components['schemas']
type Round = Schemas['ProcessedRoundResponse']

const PATH = '/api/teacher/applications'
const TOPIC = { id: 5, title: '选题系统', capacity: 2, occupied: 1 }

const round = (fields: Partial<Round> = {}): Round => ({
  roundNo: 1,
  stage: 'PROCESSING_1',
  stageEndAt: '2099-03-10T04:00:00Z',
  processedRank: 1,
  open: true,
  ...fields,
})

const application = (id: number, fields: Partial<TeacherApplication> = {}): TeacherApplication => ({
  id,
  roundNo: 1,
  topicId: 5,
  topicTitle: '选题系统',
  preferenceRank: 1,
  status: 'SUBMITTED',
  reasonCode: null,
  reasonText: null,
  applyReason: null,
  submittedAt: '2027-03-01T04:00:00Z',
  studentNo: `202300${id}`,
  studentName: `学生${id}`,
  majorName: '软件工程',
  className: '软工 1 班',
  studentProfile: null,
  decidable: true,
  placeError: null,
  ...fields,
})

const list = (
  items: TeacherApplication[] = [application(1)],
  fields: Partial<TeacherApplications> = {},
): TeacherApplications => ({
  round: round(),
  quota: 3,
  quotaOccupied: 1,
  topics: [TOPIC],
  applications: { items, total: items.length },
  ...fields,
})

const ADMISSION: Schemas['AdmissionResponse'] = {
  id: 9,
  topicId: 5,
  applicationId: 1,
  source: 'DUAL_SELECTION',
  status: 'PENDING',
  createdAt: '2027-03-05T04:00:00Z',
  decidedAt: null,
}

const RETURNED: Schemas['ApplicationResponse'] = {
  id: 1,
  roundId: 1,
  topicId: 5,
  preferenceRank: 1,
  status: 'RETURNED',
  applyReason: null,
  submittedAt: '2027-03-01T04:00:00Z',
}

/** @param get called with the address of every GET of the list */
async function openPage(
  get: (url: string) => TeacherApplications | Promise<TeacherApplications> = () => list(),
  handlers: Record<string, () => FakeResponse> = {},
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 't01', role: 'TEACHER' } }),
    [`GET ${PATH}`]: async ({ url }) => ({ status: 200, body: await get(url) }),
    ...handlers,
  })
  const page = await openApp('/teacher/batches/7/applications')
  return {
    page,
    lists: () => requests.map(({ url }) => url).filter((url) => url.startsWith(`${PATH}?`)),
    writes: () =>
      requests
        .filter(({ method }) => method !== 'GET')
        .map(({ url, body }) => ({ url, body: body && JSON.parse(body) })),
  }
}

const main = (page: Page) => page.get('main').text()
const figures = (page: Page) => page.findAll('main dl > div').map((figure) => figure.text())
const rows = (page: Page) => page.findAll('.el-table:not(.el-table--small) tbody tr')
const cells = (part: Pick<Page, 'findAll'>) => part.findAll('td').map((cell) => cell.text())
/** The text of the column with the buttons, which is only there while something can be done */
function actions(row: Page) {
  const cell = row.find('.el-table-fixed-column--right')
  return cell.exists() ? cell.text() : ''
}
const onlyDecidable = (page: Page) => page.get<HTMLInputElement>('main input[type="checkbox"]')

async function focus() {
  window.dispatchEvent(new Event('focus'))
  await flushPromises()
}

describe('申请列表', () => {
  it('显示名额、题目的余量，以及学生、题目、轮次、志愿序号、状态和本人填写的理由', async () => {
    const { page } = await openPage(() =>
      list([
        application(1),
        application(2, {
          preferenceRank: 2,
          status: 'RETURNED',
          reasonCode: 'TEACHER',
          reasonText: '<i>方向</i>不符',
          decidable: false,
        }),
      ]),
    )

    expect(figures(page)).toEqual(['名额3', '已占用1', '余量2'])
    expect(cells(page.get('.el-table--small tbody tr'))).toEqual(['选题系统', '2', '1', '1'])
    expect(cells(rows(page)[0]!).slice(1, 9)).toEqual([
      '2023001',
      '学生1',
      '软件工程',
      '软工 1 班',
      '选题系统',
      '1',
      '1',
      '已提交',
    ])
    expect(cells(rows(page)[1]!)[8]).toMatch(/^已退回\s*教师退回：<i>方向<\/i>不符$/)
  })

  it('展开后原样显示个人简介和申请理由，刷新后仍然展开', async () => {
    const studentProfile = '<b>熟悉</b> Java\n会 Vue'
    const { page, lists } = await openPage(() => list([application(1, { studentProfile })]))

    await click(rows(page)[0]!.get('[aria-label="展开当前行"]'))
    await focus()

    expect(lists()).toHaveLength(2)
    expect(cells(page.get('.el-descriptions'))).toEqual([
      '个人简介',
      studentProfile,
      '申请理由',
      '—',
    ])
  })

  it('按题目和“只看本段可处理的”筛选，在服务端分页，改变条件后回到第一页', async () => {
    const { page, lists } = await openPage(() =>
      list(undefined, { applications: { items: [application(1)], total: 45 } }),
    )

    await click(page.get('.el-pagination .btn-next'))
    await choose(page, '题目', '选题系统')
    await click(page.get('.el-pagination .btn-next'))
    await onlyDecidable(page).setValue(false)
    await flushPromises()

    expect(lists()).toEqual([
      `${PATH}?batchId=7&decidableOnly=true&page=1&size=20`,
      `${PATH}?batchId=7&decidableOnly=true&page=2&size=20`,
      `${PATH}?batchId=7&topicId=5&decidableOnly=true&page=1&size=20`,
      `${PATH}?batchId=7&topicId=5&decidableOnly=true&page=2&size=20`,
      `${PATH}?batchId=7&topicId=5&decidableOnly=false&page=1&size=20`,
    ])
  })

  it('较早条件的响应迟到时，不覆盖当前条件的结果', async () => {
    let answer!: (late: TeacherApplications) => void
    const late = new Promise<TeacherApplications>((resolve) => (answer = resolve))
    const answers = [list(), late, list([application(2)])]
    const { page } = await openPage(() => answers.shift()!)

    await focus()
    await onlyDecidable(page).setValue(false)
    await flushPromises()
    answer(list())
    await flushPromises()

    expect(rows(page).map((row) => cells(row)[2])).toEqual(['学生2'])
  })

  it('不在处理分段时打开，显示全部申请，说明只在处理分段中录取或退回', async () => {
    const filling = round({ stage: 'FILLING', processedRank: 0, open: false })
    const { page, lists } = await openPage(() =>
      list([application(1, { decidable: false })], { round: filling }),
    )

    expect(main(page)).toContain('申请只能在处理分段中录取或退回')
    expect(onlyDecidable(page).element.checked).toBe(false)
    expect(lists().at(-1)).toContain('decidableOnly=false')
    expect(actions(rows(page)[0]!)).toBe('')
  })

  it('第一轮填报开始前说明何时可以查看', async () => {
    const { page } = await openPage(() => list([], { round: null }))

    expect(main(page)).toContain('第一轮填报开始后可以查看申请')
    expect(page.find('main form').exists()).toBe(false)
  })
})

describe('录取', () => {
  it('确认后录取，确认时说明教师不能撤销、其他志愿会关闭；之后等待学生确认（AC-12）', async () => {
    let present = list()
    const { page, writes } = await openPage(() => present, {
      [`POST ${PATH}/1/admit`]: () => {
        present = list([application(1, { status: 'ADMITTED', decidable: false })], {
          quotaOccupied: 2,
          topics: [{ ...TOPIC, occupied: 2 }],
        })
        return { status: 200, body: ADMISSION }
      },
    })
    expect(main(page)).toContain('本段处理志愿序号为 1 的申请，结束时仍未处理的由系统退回')

    await click(button(rows(page)[0]!, '录取'))
    const text = page.get('.el-message-box').text()
    expect(text).toContain('确定录取 2023001 学生1 到题目“选题系统”吗？')
    expect(text).toContain('您不能撤销，只有管理员可以解除')
    expect(text).toContain('该学生本轮的其他志愿会同时关闭')
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes()).toEqual([{ url: `${PATH}/1/admit`, body: null }])
    expect(cells(rows(page)[0]!)[8]).toBe('已录取，待确认')
    expect(actions(rows(page)[0]!)).toBe('')
    expect(figures(page)).toEqual(['名额3', '已占用2', '余量1'])
  })

  it('取消确认时不录取', async () => {
    const { page, writes } = await openPage()

    await click(button(rows(page)[0]!, '录取'))
    await click(button(page, '取消'))

    expect(writes()).toHaveLength(0)
  })

  it.each([
    ['题目已录满', 'TOPIC_QUOTA_EXHAUSTED'],
    ['该专业在本题的配额已满', 'MAJOR_QUOTA_EXHAUSTED'],
    ['名额已用完', 'TEACHER_QUOTA_EXHAUSTED'],
  ] as const)('%s时不能录取，并说明原因，仍可以退回', async (reason, placeError) => {
    const { page } = await openPage(() => list([application(1, { placeError })]))

    expect(button(rows(page)[0]!, '录取').element.disabled).toBe(true)
    expect(button(rows(page)[0]!, '退回').element.disabled).toBe(false)
    expect(actions(rows(page)[0]!)).toContain(reason)
  })

  it('志愿序号不是本段的申请不能录取或退回（AC-35 ①）', async () => {
    const { page } = await openPage(() =>
      list([application(1), application(2, { preferenceRank: 2, decidable: false })]),
    )

    expect(actions(rows(page)[0]!)).toMatch(/^录取\s*退回$/)
    expect(actions(rows(page)[1]!)).toBe('')
  })

  it('录取时已进入下一分段（409），显示服务器的原因并重新加载（AC-35 ①）', async () => {
    let present = list()
    const detail = '现在不处理这一志愿序号的申请'
    const { page } = await openPage(() => present, {
      [`POST ${PATH}/1/admit`]: () =>
        problem(409, 'NOT_CURRENT_PREFERENCE_STAGE', { title: detail, detail }),
    })

    await click(button(rows(page)[0]!, '录取'))
    present = list([application(1, { decidable: false })], {
      round: round({ stage: 'PROCESSING_2', processedRank: 2 }),
    })
    await click(button(page, '确定'))

    expect(page.get('.el-message').text()).toContain(detail)
    expect(main(page)).toContain('本段处理志愿序号为 2 的申请')
    expect(actions(rows(page)[0]!)).toBe('')
  })

  it('本段已截止、管理员尚未推进时不能录取或退回，并说明原因（AC-14）', async () => {
    const over = round({ stageEndAt: '2026-01-01T01:00:00Z', open: false })
    const { page } = await openPage(() => list(undefined, { round: over }))

    expect(main(page)).toContain('本段已截止，等待管理员推进，不能再录取或退回')
    expect(actions(rows(page)[0]!)).toBe('')
  })

  it('末页的最后一条处理后不再显示，转到前一页', async () => {
    let total = 21
    const { page, lists } = await openPage(
      (url) => {
        const last = total > 20 ? [application(21)] : []
        const items = url.includes('page=2') ? last : [application(1)]
        return list(undefined, { applications: { items, total } })
      },
      {
        [`POST ${PATH}/21/admit`]: () => {
          total = 20
          return { status: 200, body: { ...ADMISSION, applicationId: 21 } }
        },
      },
    )

    await click(page.get('.el-pagination .btn-next'))
    await click(button(rows(page)[0]!, '录取'))
    await click(button(page, '确定'))

    expect(lists().at(-1)).toContain('page=1')
    expect(rows(page).map((row) => cells(row)[2])).toEqual(['学生1'])
  })
})

describe('退回', () => {
  const dialog = (page: Page) => page.find('[role="dialog"]')

  it.each([
    ['填写理由', ' 方向不符\n请报其他题目 ', '方向不符\n请报其他题目'],
    ['不填理由', ' ', null],
  ])('%s并退回，对话框说明该学生不能再报这道题目', async (_, entered, reason) => {
    let present = list()
    const { page, writes } = await openPage(() => present, {
      [`POST ${PATH}/1/return`]: () => {
        const fields = { reasonCode: 'TEACHER', reasonText: reason, decidable: false } as const
        present = list([application(1, { status: 'RETURNED', ...fields })])
        return { status: 200, body: RETURNED }
      },
    })

    await click(button(rows(page)[0]!, '退回'))
    expect(dialog(page).text()).toContain('2023001 学生1')
    expect(dialog(page).text()).toContain('该学生在本批次中不能再报题目“选题系统”')
    const input = field(dialog(page), '理由（可以不填，学生可以看到）')
    expect(input.attributes('maxlength')).toBe('500')
    await input.setValue(entered)
    await click(button(dialog(page), '确认退回'))

    expect(writes()).toEqual([{ url: `${PATH}/1/return`, body: { reason } }])
    expect(dialog(page).exists()).toBe(false)
    expect(cells(rows(page)[0]!)[8]).toMatch(/^已退回\s*教师退回/)
  })

  it('填写理由时本段截止（409），显示原因，关闭对话框并重新加载（AC-14）', async () => {
    let present = list()
    const { page } = await openPage(() => present, {
      [`POST ${PATH}/1/return`]: () => problem(409, 'STAGE_CLOSED'),
    })

    await click(button(rows(page)[0]!, '退回'))
    present = list(undefined, { round: round({ open: false }) })
    await click(button(dialog(page), '确认退回'))

    expect(page.get('.el-message').text()).toContain('当前阶段不允许此操作')
    expect(dialog(page).exists()).toBe(false)
    expect(actions(rows(page)[0]!)).toBe('')
  })
})
