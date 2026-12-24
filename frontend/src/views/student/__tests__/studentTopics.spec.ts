import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import type { components } from '@/api/schema'
import type {
  CurrentRound,
  StudentTopic,
  StudentTopicDetails,
  StudentTopics,
} from '@/api/studentTopics'
import {
  button,
  click,
  fakeServer,
  field,
  openApp,
  problem,
  type FakeResponse,
} from '@/__tests__/testApp'
import { allocationRound, focus, round } from './studentData'

type Page = DOMWrapper<Element>

const topic = (id: number, fields: Partial<StudentTopic> = {}): StudentTopic => ({
  id,
  title: `题目 ${id}`,
  topicType: '设计',
  topicSource: '自拟',
  teacherName: '李老师',
  capacity: 2,
  remainingPlaces: 1,
  activeApplications: 4,
  applicationLimit: 6,
  applied: false,
  unavailableReason: null,
  ...fields,
})

/** What the server returns for a new application */
const application = (
  fields: Partial<components['schemas']['ApplicationResponse']> = {},
): components['schemas']['ApplicationResponse'] => ({
  id: 9,
  roundId: 1,
  topicId: 5,
  preferenceRank: 2,
  status: 'SUBMITTED',
  applyReason: null,
  submittedAt: '2027-03-08T01:00:00Z',
  ...fields,
})

const list = (
  present: CurrentRound | null = round(),
  items: StudentTopic[] = [topic(5)],
): StudentTopics => ({ round: present, topics: { items, total: items.length && 45 } })

const DETAILS: StudentTopicDetails = {
  round: round(),
  topic: topic(5),
  requirements: '熟悉 Java',
  content: '<b>第一行</b>\n第二行',
  eligibleMajors: ['软件工程', '网络工程'],
  reviewComment: '同意',
  teacherTitle: '副教授',
  teacherResearchArea: '数据库',
  teacherContact: null,
}

const LIST = '/student/batches/7/topics'

async function openPage(
  path: string,
  get: () => StudentTopics = list,
  handlers: Record<string, () => FakeResponse> = {},
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role: 'STUDENT' } }),
    'GET /api/student/topics': () => ({ status: 200, body: get() }),
    'GET /api/student/topics/5': () => ({ status: 200, body: DETAILS }),
    ...handlers,
  })
  const page = await openApp(path)
  const urls = (part: string) => requests.map(({ url }) => url).filter((url) => url.includes(part))
  return {
    page,
    lists: () => urls('/student/topics?'),
    details: () => urls('/student/topics/5'),
    submitted: () =>
      requests.filter(({ method }) => method === 'POST').map(({ body }) => JSON.parse(body!)),
  }
}

const rows = (page: Page) => page.findAll('tbody tr')
const main = (page: Page) => page.get('main').text()
const figures = (page: Page) => page.findAll('main dl > div').map((figure) => figure.text())
const address = () => location.pathname + location.search

async function follow(page: Page, text: string) {
  await page
    .findAll('main a')
    .find((link) => link.text() === text)!
    .trigger('click')
  await flushPromises()
}

async function pass(seconds: number) {
  vi.advanceTimersByTime(seconds * 1000)
  await flushPromises()
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] })
})

afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe('可选题目列表', () => {
  it('显示轮次、已报志愿数，以及每道题目的教师、容量、余量和已报人数', async () => {
    const { page } = await openPage(LIST, () => list(round(), [topic(5, { applied: true })]))

    expect(main(page)).toContain('轮次第 1 轮本轮已报志愿1 / 3')
    expect(
      rows(page)[0]!
        .findAll('td')
        .map((cell) => cell.text()),
    ).toEqual(['题目 5', '李老师', '2', '1', '4 / 6', '本人已报', ''])
    expect(rows(page)[0]!.classes()).not.toContain('unavailable')
  })

  it.each([
    ['APPLICATION_LIMIT_REACHED', '选报已满（4 / 6）'],
    ['TOPIC_QUOTA_EXHAUSTED', '题目已录满'],
    ['MAJOR_QUOTA_EXHAUSTED', '本专业配额已满'],
    ['REAPPLY_NOT_ALLOWED', '已被退回或已拒绝，不能再报'],
    ['INVALID_STATE_TRANSITION', '本轮报过这道题，不能再报'],
  ] as const)('题目因 %s 不可选时置灰，说明为“%s”（AC-57）', async (unavailableReason, text) => {
    const { page } = await openPage(LIST, () => list(round(), [topic(5, { unavailableReason })]))

    expect(rows(page)[0]!.classes()).toContain('unavailable')
    expect(rows(page)[0]!.text()).toContain(text)
    expect(button(page, '填报').element.disabled).toBe(true)
  })

  it('本人已报的题目选报已满时，两者都显示', async () => {
    const full = topic(5, { applied: true, unavailableReason: 'APPLICATION_LIMIT_REACHED' })
    const { page } = await openPage(LIST, () => list(round(), [full]))

    expect(rows(page)[0]!.classes()).toContain('unavailable')
    expect(rows(page)[0]!.text()).toContain('本人已报')
    expect(rows(page)[0]!.text()).toContain('选报已满（4 / 6）')
  })

  it.each([
    ['PREFERENCE_LIMIT_REACHED', 'FILLING', '已报满 3 个志愿'],
    ['STUDENT_ALREADY_ADMITTED', 'FILLING', '您已匹配，只能浏览'],
    ['STUDENT_EXCLUDED_FROM_BATCH', 'FILLING', '您已退出本批次，只能浏览'],
    ['STAGE_CLOSED', 'FILLING', '本轮填报已截止，只能浏览'],
    ['STAGE_CLOSED', 'PROCESSING_1', '现在不是填报阶段，只能浏览'],
    ['STAGE_CLOSED', 'PREF_CLOSED', '调剂志愿填报已结束，等待调剂结果'],
    ['STAGE_CLOSED', 'FROZEN', '调剂志愿填报已结束，等待调剂结果'],
    ['STAGE_CLOSED', 'COMMITTED', '调剂已结束'],
  ] as const)(
    '因 %s 不能提交志愿时（%s），列表和详情都提示“%s”，不能填报（AC-57、AC-58）',
    async (unavailableReason, stage, text) => {
      const present = round({ unavailableReason, stage })
      const { page } = await openPage(LIST, () => list(present), {
        'GET /api/student/topics/5': () => ({ status: 200, body: { ...DETAILS, round: present } }),
      })
      expect(main(page)).toContain(text)
      expect(button(page, '填报').element.disabled).toBe(true)
      expect(figures(page).some((figure) => figure.includes('已报'))).toBe(stage === 'FILLING')

      await follow(page, '题目 5')
      expect(main(page)).toContain(text)
      expect(button(page, '填报').element.disabled).toBe(true)
    },
  )

  it('填报调剂志愿时说明调剂的规则，列出服务器给出的题目，提交到调剂轮（AC-64 ①）', async () => {
    let present = list(allocationRound({ activeApplications: 0 }), [topic(5), topic(6)])
    const { page, submitted } = await openPage(LIST, () => present, {
      'POST /api/student/applications': () => {
        present = list(allocationRound(), [topic(5, { applied: true }), topic(6)])
        return { status: 201, body: application({ roundId: 3 }) }
      },
    })
    expect(main(page)).toContain('轮次调剂已报调剂志愿0 / 3')
    expect(main(page)).toContain('从还有余量的题目中选择至多 3 个，按您的顺序优先分配')
    expect(main(page)).toContain('不填写视为服从随机分配')
    expect(main(page)).toContain('调剂结果提交后直接生效，不需要确认，也不能拒绝')
    expect(rows(page).map((row) => row.find('td').text())).toEqual(['题目 5', '题目 6'])

    await click(button(rows(page)[0]!, '填报'))
    // Nobody would read a reason
    expect(page.find('.el-dialog textarea').exists()).toBe(false)
    await page.get('.el-dialog form').trigger('submit')
    await flushPromises()

    expect(submitted()).toEqual([{ roundId: 3, topicId: 5, applyReason: null }])
    expect(main(page)).toContain('已报调剂志愿1 / 3')
    expect(rows(page)[0]!.text()).toContain('本人已报')
  })

  it('报满 K 个调剂志愿时提示，不能再填报，仍说明调剂的规则（AC-64 ②）', async () => {
    const { page } = await openPage(LIST, () =>
      list(
        allocationRound({ activeApplications: 3, unavailableReason: 'PREFERENCE_LIMIT_REACHED' }),
      ),
    )

    expect(main(page)).toContain('已报调剂志愿3 / 3')
    expect(main(page)).toContain('已报满 3 个志愿')
    expect(main(page)).toContain('按您的顺序优先分配')
    expect(button(page, '填报').element.disabled).toBe(true)
  })

  it.each([
    ['STUDENT_ALREADY_ADMITTED', '您已匹配，只能浏览'],
    ['STUDENT_EXCLUDED_FROM_BATCH', '您已退出本批次，只能浏览'],
    ['STAGE_CLOSED', '本轮填报已截止，只能浏览'],
  ] as const)(
    '因 %s 不能填报调剂志愿时，只提示“%s”，不说明如何填报（AC-64）',
    async (unavailableReason, text) => {
      const { page } = await openPage(LIST, () => list(allocationRound({ unavailableReason })))

      expect(main(page)).toContain(text)
      expect(main(page)).not.toContain('现在填报调剂志愿')
      expect(button(page, '填报').element.disabled).toBe(true)
    },
  )

  it('第一轮开始前说明题目尚未发布', async () => {
    const { page } = await openPage(LIST, () => list(null, []))

    expect(main(page)).toContain('题目尚未发布')
    expect(page.find('table').exists()).toBe(false)
  })

  it('关键字、“仅显示可报”和分页在服务端完成，改变条件后回到第一页（AC-57）', async () => {
    const { page, lists } = await openPage(LIST)

    await field(page, '题目名称或教师姓名包含').setValue(' 系统&x ')
    await page.get('main form').trigger('submit')
    await flushPromises()
    await page.get('.el-pagination .btn-next').trigger('click')
    await flushPromises()
    await page.get<HTMLInputElement>('main input[type="checkbox"]').setValue(true)
    await flushPromises()

    const keyword = encodeURIComponent('系统&x')
    expect(lists()).toEqual([
      '/api/student/topics?batchId=7&availableOnly=false&page=1&size=20',
      `/api/student/topics?batchId=7&keyword=${keyword}&availableOnly=false&page=1&size=20`,
      `/api/student/topics?batchId=7&keyword=${keyword}&availableOnly=false&page=2&size=20`,
      `/api/student/topics?batchId=7&keyword=${keyword}&availableOnly=true&page=1&size=20`,
    ])
  })

  it('选中“仅显示可报”时，还没有查询的关键字一并生效', async () => {
    const { page } = await openPage(LIST)

    await field(page, '题目名称或教师姓名包含').setValue(' 系统 ')
    await page.get('main input[type="checkbox"]').setValue(true)

    await vi.waitFor(() =>
      expect(decodeURIComponent(address())).toBe(`${LIST}?keyword=系统&availableOnly=true`),
    )
  })

  it('较早条件的响应迟到时，不覆盖当前条件的结果', async () => {
    let answer!: (response: FakeResponse) => void
    const late = new Promise<FakeResponse>((resolve) => (answer = resolve))
    const answers = [
      { status: 200, body: list() },
      late,
      { status: 200, body: list(round(), [topic(6)]) },
    ]
    fakeServer({
      'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role: 'STUDENT' } }),
      'GET /api/student/topics': () => answers.shift(),
    })
    const page = await openApp(LIST)

    await focus()
    await page.get<HTMLInputElement>('main input[type="checkbox"]').setValue(true)
    await flushPromises()
    answer({ status: 200, body: list() })
    await flushPromises()

    expect(rows(page).map((row) => row.find('td').text())).toEqual(['题目 6'])
  })
})

describe('题目详情', () => {
  it('显示决策 0017 规定的字段，文本原样显示', async () => {
    const { page } = await openPage('/student/topics/5')

    expect(page.get('h1').text()).toBe('题目 5')
    expect(main(page)).toContain('可报')
    expect(figures(page)).toEqual(['容量2', '余量1', '已报 / 上限4 / 6'])
    expect(page.findAll('main h2').map((heading) => heading.text())).toEqual([
      '题目说明',
      '指导教师',
    ])
    expect(
      page.findAll('main tr').map((row) => row.findAll('th, td').map((cell) => cell.text())),
    ).toEqual([
      ['类型', '设计'],
      ['来源', '自拟'],
      ['面向专业', '软件工程、网络工程'],
      ['要求', '熟悉 Java'],
      ['研究内容', '<b>第一行</b>\n第二行'],
      ['审核意见', '同意'],
      ['姓名', '李老师'],
      ['职称', '副教授'],
      ['研究方向', '数据库'],
      ['联系方式', '—'],
    ])
  })

  it('返回列表时，页码和筛选条件不变', async () => {
    const path = `${LIST}?keyword=a%26b&availableOnly=true&page=2`
    const { page, lists } = await openPage(path)

    await follow(page, '题目 5')
    expect(location.pathname).toBe('/student/topics/5')
    await follow(page, '返回列表')

    expect(address()).toBe(path)
    expect(field(page, '题目名称或教师姓名包含').element.value).toBe('a&b')
    expect(lists()).toHaveLength(2)
    expect(lists()[1]).toBe(lists()[0])
  })

  it('重新获得焦点时刷新余量', async () => {
    let remainingPlaces = 1
    const { page } = await openPage('/student/topics/5', list, {
      'GET /api/student/topics/5': () => ({
        status: 200,
        body: { ...DETAILS, topic: topic(5, { remainingPlaces }) },
      }),
    })

    remainingPlaces = 0
    await focus()

    expect(figures(page)).toContain('余量0')
  })

  it('填报期每 20 秒刷新一次，其他阶段不定时刷新', async () => {
    let present = round()
    const { details } = await openPage('/student/topics/5', list, {
      'GET /api/student/topics/5': () => ({ status: 200, body: { ...DETAILS, round: present } }),
    })

    present = round({ stage: 'PROCESSING_1', unavailableReason: 'STAGE_CLOSED' })
    await pass(20)
    expect(details()).toHaveLength(2)
    await pass(60)
    expect(details()).toHaveLength(2)
  })

  it('题目不可见时提示原因，仍可以返回', async () => {
    const { page } = await openPage('/student/topics/5', list, {
      'GET /api/student/topics/5': () => problem(404, 'NOT_FOUND'),
    })

    expect(page.get('.el-message').text()).toContain('请求的内容不存在')
    expect(main(page)).toContain('返回列表')
  })
})

describe.each([LIST, '/student/topics/5'])('在 %s 填报', (path) => {
  /** Both pages show the same topic */
  const openTopic = (get: () => StudentTopic, submit: () => FakeResponse) =>
    openPage(path, () => list(round(), [get()]), {
      'GET /api/student/topics/5': () => ({ status: 200, body: { ...DETAILS, topic: get() } }),
      'POST /api/student/applications': submit,
    })

  async function apply(page: Page, reason: string) {
    await click(button(page, '填报'))
    await field(page, '申请理由（可以不填）').setValue(reason)
    await page.get('.el-dialog form').trigger('submit')
    await flushPromises()
  }

  it.each([
    [' 感兴趣\n做过类似项目 ', { applyReason: '感兴趣\n做过类似项目' }],
    [' ', { applyReason: null }],
  ])('申请理由可以不填（%j）；提交后显示本人已报，不能再填报', async (reason, sent) => {
    let applied = false
    const { page, submitted } = await openTopic(
      () => topic(5, { applied }),
      () => {
        applied = true
        return { status: 201, body: application(sent) }
      },
    )

    await apply(page, reason)

    expect(submitted()).toEqual([{ roundId: 1, topicId: 5, ...sent }])
    expect(page.find('.el-dialog').exists()).toBe(false)
    expect(main(page)).toContain('本人已报')
    expect(page.findAll('main button').map((found) => found.text())).not.toContain('填报')
  })

  it('名额已被他人占满时（409），提示原因并刷新页面（AC-04）', async () => {
    let present = topic(5)
    const text = '该题目的选报人数已满'
    const { page } = await openTopic(
      () => present,
      () => {
        present = topic(5, {
          activeApplications: 6,
          unavailableReason: 'APPLICATION_LIMIT_REACHED',
        })
        return problem(409, 'APPLICATION_LIMIT_REACHED', { title: text, detail: text })
      },
    )

    await apply(page, '')

    expect(page.get('.el-message').text()).toContain(text)
    expect(page.find('.el-dialog').exists()).toBe(false)
    expect(main(page)).toContain('选报已满（6 / 6）')
    expect(button(page, '填报').element.disabled).toBe(true)
  })

  it('对话框显示题目，申请理由最多 500 字，取消时不提交', async () => {
    const { page, submitted } = await openTopic(
      () => topic(5),
      () => problem(500, 'INTERNAL_ERROR'),
    )

    await click(button(page, '填报'))
    expect(page.get('.el-dialog').text()).toContain('填报：题目 5')
    expect(field(page, '申请理由（可以不填）').attributes('maxlength')).toBe('500')
    await click(button(page, '取消'))

    expect(page.find('.el-dialog').exists()).toBe(false)
    expect(submitted()).toEqual([])
  })

  it('因其他原因失败时，对话框和已填的理由保留', async () => {
    const { page } = await openTopic(
      () => topic(5),
      () => problem(500, 'INTERNAL_ERROR'),
    )

    await apply(page, '感兴趣')

    expect(page.get('.el-message').text()).toContain('操作失败')
    expect(field(page, '申请理由（可以不填）').element.value).toBe('感兴趣')
  })
})

describe('列表的刷新', () => {
  it('填报期每 20 秒刷新一次，刷新时不清空列表，筛选条件不变', async () => {
    let remainingPlaces = 1
    const { page, lists } = await openPage(`${LIST}?keyword=a&page=2`, () =>
      list(round(), [topic(5, { remainingPlaces })]),
    )
    await field(page, '题目名称或教师姓名包含').setValue('not submitted')
    const row = rows(page)[0]!.element

    remainingPlaces = 0
    await pass(19)
    expect(lists()).toHaveLength(1)
    await pass(1)

    expect(lists()).toHaveLength(2)
    expect(lists()[1]).toBe(lists()[0])
    expect(rows(page)[0]!.element).toBe(row)
    expect(rows(page)[0]!.findAll('td')[3]!.text()).toBe('0')
    expect(field(page, '题目名称或教师姓名包含').element.value).toBe('not submitted')
  })

  it('离开页面后停止定时刷新，也不再响应焦点', async () => {
    const { page, lists } = await openPage(LIST)

    await follow(page, '批次')
    expect(vi.getTimerCount()).toBe(0)
    await pass(60)
    await focus()

    expect(lists()).toHaveLength(1)
  })

  it('标签页隐藏时不刷新，重新获得焦点时立即刷新', async () => {
    const { lists } = await openPage(LIST)

    const hidden = vi.spyOn(document, 'hidden', 'get').mockReturnValue(true)
    await pass(60)
    expect(lists()).toHaveLength(1)
    hidden.mockReturnValue(false)
    await focus()

    expect(lists()).toHaveLength(2)
  })

  it('不在填报期时没有定时刷新，进入填报期后开始', async () => {
    let stage: CurrentRound['stage'] = 'PROCESSING_1'
    const { lists } = await openPage(LIST, () => list(round({ stage })))

    await pass(60)
    expect(lists()).toHaveLength(1)
    stage = 'FILLING'
    await focus()
    await pass(20)

    expect(lists()).toHaveLength(3)
  })
})
