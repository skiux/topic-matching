import { describe, expect, it } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  button,
  choose,
  click,
  fakeServer,
  field,
  openApp,
  type FakeResponse,
} from '@/__tests__/testApp'
import { started } from './batchData'

const TOPIC = {
  id: 5,
  title: '<b>图像检索</b>',
  teacherId: 1,
  teacherNo: 't01',
  teacherName: '王老师',
  capacity: 2,
  occupied: 1,
  reviewStatus: 'PENDING_REVIEW',
}

const PATH = '/admin/batches/7/topics'

async function openTopics(path = PATH, handlers: Parameters<typeof fakeServer>[0] = {}) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: started() }),
    'GET /api/admin/topics': () => ({ status: 200, body: { items: [TOPIC], total: 45 } }),
    ...handlers,
  })
  const page = await openApp(path)
  const lists = () => requests.map(({ url }) => url).filter((url) => url.includes('/topics?'))
  return { page, lists }
}

it('题目列表显示教师、状态和占用，并链接到题目', async () => {
  const { page } = await openTopics()

  expect(page.findAll('tbody td').map((cell) => cell.text())).toEqual([
    '<b>图像检索</b>',
    '王老师（t01）',
    '待审核',
    '2',
    '1',
  ])
  expect(page.get('tbody .el-tag').attributes('title')).toBe('PENDING_REVIEW')
  expect(page.get('tbody a').attributes('href')).toBe('/admin/topics/5')
  expect(page.get('nav [aria-current="page"]').text()).toBe('题目')
})

describe('地址中的条件', () => {
  const CONDITIONS = '?status=PENDING_REVIEW&keyword=t01&page=3'
  const FILTER = 'batchId=7&status=PENDING_REVIEW&keyword=t01'

  it('超出范围的页码改为最后一页，后退时不会再回到这一页', async () => {
    const entries = history.length
    const { page, lists } = await openTopics(`${PATH}?status=PENDING_REVIEW&keyword=t01&page=9`)

    expect(field(page, '名称、工号或姓名包含').element.value).toBe('t01')
    expect(page.get('.el-select').text()).toBe('待审核')
    expect(location.search).toBe(CONDITIONS)
    expect(history.length).toBe(entries)
    expect(lists()).toEqual([
      `/api/admin/topics?${FILTER}&page=9&size=20`,
      `/api/admin/topics?${FILTER}&page=3&size=20`,
    ])
  })

  it('查看题目后，从“题目”返回时条件和页码不变', async () => {
    const body = { batchId: 7, teacherId: 1, teacherNo: 't01', teacherName: '王老师' }
    const topic = { ...TOPIC, topicType: null, topicSource: null, content: null }
    const { page } = await openTopics(PATH + CONDITIONS, {
      'GET /api/admin/topics/5': () => ({
        status: 200,
        body: { ...body, topic: { ...topic, eligibleMajors: [], requirements: null } },
      }),
      'GET /api/admin/topics/5/quotas': () => ({
        status: 200,
        body: { topicId: 5, capacity: 2, occupied: 1, majors: [], rounds: [] },
      }),
    })

    await click(page.get('tbody a'))
    expect(location.pathname).toBe('/admin/topics/5')
    await click(page.get('main nav [aria-current]'))

    expect(location.pathname + location.search).toBe(PATH + CONDITIONS)
    expect(field(page, '名称、工号或姓名包含').element.value).toBe('t01')
  })

  it('条件没有变化时，查询重新加载列表', async () => {
    const { page, lists } = await openTopics(PATH + CONDITIONS)

    await field(page, '名称、工号或姓名包含').setValue('t01')
    await click(button(page, '查询'))
    expect(location.search).toBe('?status=PENDING_REVIEW&keyword=t01')
    await click(button(page, '查询'))

    expect(lists()).toHaveLength(3)
    expect(lists()[2]).toBe(lists()[1])
  })

  it('离开后才返回的响应不改变下一个页面的地址', async () => {
    let respond!: (response: FakeResponse) => void
    let list: () => FakeResponse | Promise<FakeResponse> = () => ({
      status: 200,
      body: { items: [TOPIC], total: 45 },
    })
    const { page } = await openTopics(PATH, { 'GET /api/admin/topics': () => list() })
    list = () => new Promise((resolve) => (respond = resolve))
    await click(page.findAll('.el-pager .number')[2]!)
    expect(location.search).toBe('?page=3')

    await click(page.findAll('nav a').find((link) => link.text() === '批次')!)
    respond({ status: 200, body: { items: [], total: 25 } })
    await flushPromises()

    expect(location.pathname + location.search).toBe('/admin/batches')
  })
})

it('题目列表按状态和关键字筛选，在服务端分页', async () => {
  const { page, lists } = await openTopics()

  await choose(page, '状态', '已撤下')
  await field(page, '名称、工号或姓名包含').setValue(' t01 ')
  await click(button(page, '查询'))
  await click(page.get('.el-pagination .btn-next'))

  const filter = 'batchId=7&status=WITHDRAWN&keyword=t01'
  expect(lists()).toEqual([
    '/api/admin/topics?batchId=7&page=1&size=20',
    `/api/admin/topics?${filter}&page=1&size=20`,
    `/api/admin/topics?${filter}&page=2&size=20`,
  ])
})
