import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import type { CurrentRound, StudentTopic, StudentTopics } from '@/api/studentTopics'
import { fakeServer, field, openApp, problem, type FakeResponse } from '@/__tests__/testApp'

type Page = DOMWrapper<Element>

const round = (fields: Partial<CurrentRound> = {}): CurrentRound => ({
  id: 1,
  roundNo: 1,
  stage: 'FILLING',
  stageEndAt: '2027-03-10T04:00:00Z',
  preferenceLimit: 3,
  activeApplications: 1,
  unavailableReason: null,
  ...fields,
})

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

const list = (
  present: CurrentRound | null = round(),
  items: StudentTopic[] = [topic(5)],
): StudentTopics => ({ round: present, topics: { items, total: items.length && 45 } })

const DETAILS = {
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
  return { page, lists: () => urls('/student/topics?'), details: () => urls('/student/topics/5') }
}

const rows = (page: Page) => page.findAll('tbody tr')
const main = (page: Page) => page.get('main').text()
const address = () => location.pathname + location.search

async function follow(page: Page, text: string) {
  await page
    .findAll('main a')
    .find((link) => link.text() === text)!
    .trigger('click')
  await flushPromises()
}

async function focus() {
  window.dispatchEvent(new Event('focus'))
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

    expect(main(page)).toContain('第 1 轮填报，本轮已报 1 / 3 个志愿')
    expect(
      rows(page)[0]!
        .findAll('td')
        .map((cell) => cell.text()),
    ).toEqual(['题目 5', '李老师', '2', '1', '4 / 6', '本人已报'])
    expect(rows(page)[0]!.classes()).not.toContain('unavailable')
  })

  it.each([
    ['APPLICATION_LIMIT_REACHED', '选报已满（4 / 6）'],
    ['TOPIC_QUOTA_EXHAUSTED', '题目已录满'],
    ['MAJOR_QUOTA_EXHAUSTED', '本专业配额已满'],
    ['REAPPLY_NOT_ALLOWED', '已被退回或已拒绝，不能再报'],
  ] as const)('题目因 %s 不可选时置灰，说明为“%s”（AC-57）', async (unavailableReason, text) => {
    const { page } = await openPage(LIST, () => list(round(), [topic(5, { unavailableReason })]))

    expect(rows(page)[0]!.classes()).toContain('unavailable')
    expect(rows(page)[0]!.text()).toContain(text)
  })

  it.each([
    ['PREFERENCE_LIMIT_REACHED', '已报满 3 个志愿'],
    ['STUDENT_ALREADY_ADMITTED', '您已匹配，只能浏览'],
    ['STUDENT_EXCLUDED_FROM_BATCH', '您已退出本批次，只能浏览'],
    ['STAGE_CLOSED', '现在不是填报阶段，只能浏览'],
  ] as const)('因 %s 不能提交志愿时，页面提示“%s”（AC-57）', async (unavailableReason, text) => {
    const { page } = await openPage(LIST, () => list(round({ unavailableReason })))

    expect(main(page)).toContain(text)
  })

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
    expect(
      page.findAll('main tr').map((row) => row.findAll('th, td').map((cell) => cell.text())),
    ).toEqual([
      ['类型', '设计'],
      ['来源', '自拟'],
      ['要求', '熟悉 Java'],
      ['研究内容', '<b>第一行</b>\n第二行'],
      ['面向专业', '软件工程、网络工程'],
      ['容量', '2'],
      ['余量', '1'],
      ['已报 / 上限', '4 / 6'],
      ['审核意见', '同意'],
      ['指导教师', '李老师'],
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

    expect(page.findAll('main tr')[6]!.text()).toContain('0')
  })

  it('题目不可见时提示原因，仍可以返回', async () => {
    const { page } = await openPage('/student/topics/5', list, {
      'GET /api/student/topics/5': () => problem(404, 'NOT_FOUND'),
    })

    expect(page.get('[role="alert"]').text()).toContain('请求的内容不存在')
    expect(main(page)).toContain('返回列表')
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

    await follow(page, '返回批次')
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
