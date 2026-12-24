import { describe, expect, it, vi } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import type { TeacherTopics, Topic } from '@/api/teacherTopics'
import { button, fakeServer, field, openApp, problem, type FakeResponse } from '@/__tests__/testApp'

type Page = DOMWrapper<Element>

const MAJORS = [
  { id: 1, name: '软件工程' },
  { id: 2, name: '网络工程' },
]

const topic = (fields: Partial<Topic> = {}): Topic => ({
  id: 5,
  title: '选题系统',
  requirements: '熟悉 Java',
  topicType: '设计',
  topicSource: '自拟',
  content: '<b>双选</b>与调剂',
  eligibleMajors: [MAJORS[0]!],
  capacity: 2,
  occupied: 0,
  reviewStatus: 'DRAFT',
  reviewComment: null,
  ...fields,
})

const REVIEW = {
  roundNo: null,
  stage: 'TOPIC_REVIEW',
  startAt: '2026-12-25T01:00:00Z',
  endAt: '2027-01-01T01:00:00Z',
} as const

const open = (...topics: Topic[]): TeacherTopics => ({
  editable: true,
  topicReview: REVIEW,
  quota: 3,
  quotaOccupied: 1,
  validCapacitySum: 2,
  majors: MAJORS,
  topics,
})

const windowOver = (...topics: Topic[]) => ({ ...open(...topics), editable: false })
const published = (...topics: Topic[]) => ({ ...windowOver(...topics), topicReview: null })

async function openTopics(
  get: () => TeacherTopics,
  handlers: Record<string, () => FakeResponse> = {},
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 't01', role: 'TEACHER' } }),
    'GET /api/teacher/topics': () => ({ status: 200, body: get() }),
    ...handlers,
  })
  const page = await openApp('/teacher/batches/7/topics')
  return { page, writes: () => requests.filter(({ method }) => method !== 'GET') }
}

const row = (page: Page) => page.find('tbody tr')
const dialog = (page: Page) => page.find('.el-dialog')
/** A closed one stays in the page for a moment */
const confirmation = (page: Page) => page.findAll('.el-message-box').at(-1)!
const major = (page: Page, id: number) =>
  dialog(page).get<HTMLInputElement>(`input[type="checkbox"][value="${id}"]`)

async function click(page: Page, text: string) {
  await button(page, text).trigger('click')
  await flushPromises()
}

async function save(page: Page) {
  await dialog(page).get('form').trigger('submit')
  await flushPromises()
}

/** Waits long enough for a dialog that closes by it to be gone */
async function pressEscape(page: Page) {
  const event = new KeyboardEvent('keydown', { code: 'Escape', bubbles: true })
  dialog(page).element.dispatchEvent(event)
  await new Promise((resolve) => setTimeout(resolve, 100))
}

const ok = () => ({ status: 200, body: topic() })

describe('我的题目', () => {
  it('显示名额、有效容量之和、截止时间，以及题目的状态、审核意见、容量和已占用（AC-03）', async () => {
    const { page } = await openTopics(() =>
      open(topic({ reviewStatus: 'RETURNED', reviewComment: '<i>范围</i>太大' })),
    )

    const text = page.get('main').text()
    expect(page.findAll('main dl > div').map((figure) => figure.text())).toEqual([
      '名额3',
      '已占用1',
      '待审核和已通过的容量2',
    ])
    expect(text).toContain('待审核和已通过的题目容量之和不能超过名额')
    expect(text).toContain('2027-01-01 09:00（北京时间）截止')
    expect(
      row(page)
        .findAll('td')
        .slice(0, 5)
        .map((cell) => cell.text()),
    ).toEqual(['选题系统', '已退回', '<i>范围</i>太大', '2', '0'])
  })

  it('新增题目时默认选中全部专业，容量为 1', async () => {
    const { page, writes } = await openTopics(open, {
      'POST /api/teacher/topics': () => ({ status: 201, body: topic() }),
    })

    await click(page, '新增题目')
    await field(dialog(page), '名称').setValue('新题目')
    await field(dialog(page), '研究内容').setValue('第一行\n第二行')
    await major(page, 2).setValue(false)
    await save(page)

    expect(writes()[0]!.url).toBe('/api/teacher/topics?batchId=7')
    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      title: '新题目',
      content: '第一行\n第二行',
      capacity: 1,
      eligibleMajorIds: [1],
    })
    expect(page.find('.el-dialog').exists()).toBe(false)
  })

  it('输入的长度限制与后端一致', async () => {
    const { page } = await openTopics(open)

    await click(page, '新增题目')

    expect(
      ['名称', '要求', '类型', '来源', '研究内容'].map((label) =>
        field(dialog(page), label).attributes('maxlength'),
      ),
    ).toEqual(['200', '2000', '50', '50', '5000'])
  })

  it('修改草稿时带出原来的内容，直接保存', async () => {
    const { page, writes } = await openTopics(() => open(topic()), {
      'PUT /api/teacher/topics/5': ok,
    })

    await click(row(page), '修改')
    expect(field(dialog(page), '研究内容').element.value).toBe('<b>双选</b>与调剂')
    expect(major(page, 1).element.checked).toBe(true)
    expect(major(page, 2).element.checked).toBe(false)
    await field(dialog(page), '名称').setValue('新名称')
    await save(page)

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      title: '新名称',
      requirements: '熟悉 Java',
      topicType: '设计',
      topicSource: '自拟',
      content: '<b>双选</b>与调剂',
      capacity: 2,
      eligibleMajorIds: [1],
    })
  })

  it('清空容量后直接保存时，容量不变', async () => {
    const { page, writes } = await openTopics(() => open(topic({ capacity: 3 })), {
      'PUT /api/teacher/topics/5': ok,
    })
    await click(row(page), '修改')

    // In this order when the Enter key is pressed in the field
    await field(dialog(page), '容量').setValue('')
    await field(dialog(page), '容量').trigger('change')
    await save(page)

    expect(JSON.parse(writes()[0]!.body!).capacity).toBe(3)
  })

  it('修改已通过的题目前提示须重新审核，取消后输入保留，保存后回到待审核（AC-03）', async () => {
    let present = topic({ reviewStatus: 'APPROVED' })
    const { page, writes } = await openTopics(() => open(present), {
      'PUT /api/teacher/topics/5': () => {
        present = topic({ reviewStatus: 'PENDING_REVIEW' })
        return ok()
      },
    })

    await click(row(page), '修改')
    await field(dialog(page), '名称').setValue('新名称')
    await save(page)
    expect(page.text()).toContain('修改后须重新审核')
    await click(confirmation(page), '取消')
    expect(writes()).toHaveLength(0)
    expect(field(dialog(page), '名称').element.value).toBe('新名称')

    await save(page)
    await click(confirmation(page), '确定')
    expect(writes()).toHaveLength(1)
    expect(row(page).text()).toContain('待审核')
  })

  it('保存被拒绝时，原因显示在字段旁，输入保留', async () => {
    const errors = [{ field: 'title', reason: '不能为空' }]
    const { page } = await openTopics(open, {
      'POST /api/teacher/topics': () => problem(400, 'VALIDATION_FAILED', { errors }),
    })

    await click(page, '新增题目')
    await field(dialog(page), '来源').setValue('自拟')
    await save(page)

    await vi.waitFor(() => expect(dialog(page).get('form').text()).toContain('不能为空'))
    expect(field(dialog(page), '来源').element.value).toBe('自拟')
  })

  it('提交审核后显示待审核（AC-03）', async () => {
    let present = topic({ reviewStatus: 'RETURNED' })
    const { page } = await openTopics(() => open(present), {
      'POST /api/teacher/topics/5/submit': () => {
        present = topic({ reviewStatus: 'PENDING_REVIEW' })
        return ok()
      },
    })

    await click(row(page), '提交审核')

    expect(row(page).text()).toContain('待审核')
    expect(row(page).text()).not.toContain('提交审核')
  })

  it('容量之和超过名额时提示原因，题目仍为草稿（AC-02）', async () => {
    const { page } = await openTopics(() => open(topic()), {
      'POST /api/teacher/topics/5/submit': () =>
        problem(409, 'QUOTA_SUM_EXCEEDED', { detail: '有效题目的容量之和将超过教师名额 3' }),
    })

    await click(row(page), '提交审核')

    expect(page.get('.el-message').text()).toContain('有效题目的容量之和将超过教师名额 3')
    expect(row(page).text()).toContain('草稿')
  })

  it('提交审核时缺少内容，打开表单并在字段旁显示原因', async () => {
    const errors = [{ field: 'content', reason: '不能为空' }]
    const { page } = await openTopics(() => open(topic({ content: null })), {
      'POST /api/teacher/topics/5/submit': () => problem(400, 'VALIDATION_FAILED', { errors }),
    })

    await click(row(page), '提交审核')

    await vi.waitFor(() => expect(dialog(page).get('form').text()).toContain('不能为空'))
    expect(field(dialog(page), '名称').element.value).toBe('选题系统')
  })

  it('撤下题目须确认，撤下后不再显示', async () => {
    let topics = [topic()]
    const { page, writes } = await openTopics(() => open(...topics), {
      'POST /api/teacher/topics/5/withdraw': () => {
        topics = []
        return ok()
      },
    })

    await click(row(page), '撤下')
    expect(page.text()).toContain('撤下后不能恢复')
    expect(writes()).toHaveLength(0)
    await click(confirmation(page), '确定')

    expect(page.get('main').text()).toContain('暂无题目')
  })

  it('出题与审核期以外不能新增、修改和提交，说明时间；发布前仍可以撤下', async () => {
    const { page } = await openTopics(() => windowOver(topic()))

    expect(page.get('main').text()).toContain('2026-12-25 09:00 至 2027-01-01 09:00')
    expect(button(page, '新增题目').element.disabled).toBe(true)
    expect(button(row(page), '提交审核').element.disabled).toBe(true)
    expect(button(row(page), '撤下').element.disabled).toBe(false)
    expect(row(page).text()).not.toContain('修改')
  })

  it('题目上有录取时不能修改和撤下，并说明原因', async () => {
    const { page } = await openTopics(() => open(topic({ reviewStatus: 'APPROVED', occupied: 1 })))

    expect(row(page).text()).toContain('题目上有录取，须先由管理员解除')
    expect(button(row(page), '撤下').element.disabled).toBe(true)
    expect(button(row(page), '查看').element.disabled).toBe(false)
  })

  it('发布后只能查看，并说明原因', async () => {
    const { page } = await openTopics(() => published(topic({ reviewStatus: 'APPROVED' })))

    expect(page.get('main').text()).toContain('题目已发布')
    expect(button(page, '新增题目').element.disabled).toBe(true)
    expect(
      row(page)
        .findAll('button')
        .map((found) => found.text()),
    ).toEqual(['查看'])

    await click(row(page), '查看')
    expect(field(dialog(page), '名称').element.disabled).toBe(true)
    expect(dialog(page).text()).not.toContain('保存')
    await pressEscape(page)
    expect(dialog(page).exists()).toBe(false)
  })

  it('填写时题目已经发布（409），提示原因，表单变为只读，输入保留', async () => {
    let present = open(topic())
    const { page } = await openTopics(() => present, {
      'PUT /api/teacher/topics/5': () => problem(409, 'STAGE_CLOSED'),
    })

    await click(row(page), '修改')
    await field(dialog(page), '名称').setValue('新名称')
    present = published(topic({ reviewStatus: 'APPROVED' }))
    await save(page)

    expect(page.get('.el-message').text()).toContain('当前阶段不允许此操作')
    expect(field(dialog(page), '名称').element.value).toBe('新名称')
    expect(field(dialog(page), '名称').element.disabled).toBe(true)
    await pressEscape(page)
    expect(field(dialog(page), '名称').element.value).toBe('新名称')
  })
})
