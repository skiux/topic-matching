import { describe, expect, it } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import { button, click, fakeServer, field, openApp, type FakeResponse } from '@/__tests__/testApp'
import type { OperationLog } from '@/api/operationLogs'
import { started } from './batchData'

type Page = DOMWrapper<Element>

const PATH = '/admin/batches/7/logs'
const LIST = '/api/admin/operation-logs?batchId=7'

/** Written at 09:00:05 in Shanghai on the day of March with the number of the entry */
const log = (id: number, fields: Partial<OperationLog> = {}): OperationLog => ({
  id,
  createdAt: `2027-03-0${id}T01:00:05.678Z`,
  actor: 'admin',
  action: 'UPDATE_TOPIC_CAPACITY',
  entityType: 'TOPIC',
  entityId: 5,
  entityName: null,
  roundNo: null,
  studentNo: null,
  studentName: null,
  topicId: 5,
  topicTitle: '图像检索',
  before: { capacity: 2 },
  after: { capacity: 3 },
  reasonCode: null,
  reason: null,
  ...fields,
})

/** An admission of 张三 changes in the first round */
const admissionLog = (id: number, fields: Partial<OperationLog>) =>
  log(id, {
    entityType: 'ADMISSION',
    entityId: 12,
    roundNo: 1,
    studentNo: '2023001',
    studentName: '张三',
    ...fields,
  })

const answer = (items: OperationLog[]): FakeResponse => ({
  status: 200,
  body: { items, total: items.length && 45 },
})

/** @param respond called for every GET of the entries */
async function openLogs(respond: () => FakeResponse | Promise<FakeResponse>, conditions = '') {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: started() }),
    'GET /api/admin/majors': () => ({ status: 200, body: [{ id: 1, name: '软件工程' }] }),
    'GET /api/admin/operation-logs': respond,
  })
  const page = await openApp(PATH + conditions)
  const lists = () => requests.map(({ url }) => url).filter((url) => url.startsWith(LIST))
  return { page, lists }
}

/** The cells below a heading, with a line for each element in them */
function column(page: Page, heading: string) {
  const index = page.findAll('thead th').findIndex((found) => found.text() === heading)
  return page.findAll('tbody tr').map((row) => {
    const { children, textContent } = row.findAll('.cell')[index]!.element
    const parts = children.length ? [...children].map((child) => child.textContent) : [textContent]
    return parts.map((part) => part.replace(/\s+/g, ' ').trim()).join('\n')
  })
}

const address = () => location.pathname + location.search

describe('业务流水', () => {
  it('一名学生的记录按写入的顺序排列，含操作者、时间、操作、对象和变更前后的状态（AC-23）', async () => {
    const entries = [
      admissionLog(1, {
        actor: '2023001',
        action: 'SUBMIT_APPLICATION',
        entityType: 'APPLICATION',
        entityId: 11,
        before: null,
        after: { status: 'SUBMITTED' },
      }),
      admissionLog(2, {
        actor: 't01',
        action: 'ADMIT',
        before: { student: 'UNMATCHED', application: 'SUBMITTED' },
        after: { status: 'PENDING', student: 'MATCHED', application: 'ADMITTED' },
      }),
      admissionLog(3, {
        actor: '2023001',
        action: 'CONFIRM_ADMISSION',
        before: { status: 'PENDING', application: 'ADMITTED' },
        after: { status: 'EFFECTIVE', application: 'CONFIRMED' },
      }),
    ]
    const { page, lists } = await openLogs(() => answer(entries), '?studentNo=2023001')

    expect(lists()).toEqual([`${LIST}&studentNo=2023001&page=1&size=20`])
    expect(field(page, '学号').element.value).toBe('2023001')
    expect(column(page, '时间')).toEqual([
      '2027-03-01 09:00:05',
      '2027-03-02 09:00:05',
      '2027-03-03 09:00:05',
    ])
    expect(column(page, '操作者')).toEqual(['2023001', 't01', '2023001'])
    expect(column(page, '操作')).toEqual(['提交志愿', '录取', '确认录取'])
    expect(column(page, '轮次')).toEqual(['1', '1', '1'])
    expect(column(page, '学生')).toEqual(Array(3).fill('2023001 张三'))
    expect(column(page, '题目')).toEqual(Array(3).fill('图像检索'))
    expect(column(page, '变更')).toEqual([
      '志愿（编号 11）\n状态：已提交',
      '录取（编号 12）\n状态：待确认\n学生：未匹配 → 已匹配\n志愿：已提交 → 已录取，待确认',
      '录取（编号 12）\n状态：待确认 → 已生效\n志愿：已录取，待确认 → 已确认',
    ])
  })

  it('系统的变更没有操作者；原因码显示为文字，没有名称时显示代码，填写的原因原样显示（AC-23）', async () => {
    const { page } = await openLogs(() =>
      answer([
        admissionLog(1, { actor: null, action: 'CANCEL_ADMISSION', reasonCode: 'CONFIRM_TIMEOUT' }),
        log(2, { actor: null, reasonCode: 'ALLOCATION_SNAPSHOT_MISMATCH' }),
        log(5, { reasonCode: 'SOMETHING_NEW' }),
        admissionLog(3, { reasonCode: 'ADMIN_REVOKED', reason: '<b>录错了学生</b>' }),
        log(4, { reason: '扩招' }),
      ]),
    )

    expect(column(page, '操作者')).toEqual(['系统', '系统', 'admin', 'admin', 'admin'])
    expect(column(page, '原因')).toEqual([
      '逾期未确认',
      '数据与快照不一致',
      'SOMETHING_NEW',
      '管理员解除录取：<b>录错了学生</b>',
      '扩招',
    ])
  })

  it('没有变化的值只显示一次，去掉的显示为“—”；专业和教师显示名称，没有名称的字段和代码原样显示', async () => {
    const { page } = await openLogs(() =>
      answer([
        log(1, {
          entityType: 'MAJOR_QUOTA',
          entityName: '软件工程',
          before: { override: 3, calculated: 2 },
          after: { calculated: 2 },
        }),
        log(2, {
          entityType: 'TEACHER_QUOTA',
          entityName: '陈明',
          before: null,
          after: { capacity: 5 },
        }),
        log(3, {
          entityType: 'PARTICIPANT',
          before: { majorId: 1, status: 'UNMATCHED' },
          after: { majorId: 2, status: 'NEW_STATUS', newField: true },
        }),
      ]),
    )

    expect(column(page, '变更')).toEqual([
      '专业配额：软件工程（编号 5）\n计算配额：2\n覆盖值：3 → —',
      '教师名额：陈明（编号 5）\n名额：5',
      '参与学生（编号 5）\n专业：软件工程 → 2\n状态：未匹配 → NEW_STATUS\nnewField：是',
    ])
  })

  it('推进阶段时只列出有变化的时间窗，时间是北京时间，多项变化折叠', async () => {
    const stages = (endAt: string, startAt: string) => [
      { roundNo: null, stage: 'TOPIC_REVIEW', startAt: '2026-12-25T01:00:00Z', endAt },
      { roundNo: 1, stage: 'FILLING', startAt, endAt: '2027-01-05T01:00:00Z' },
    ]
    const planned = '2027-01-01T01:00:00Z'
    const advanced = '2026-12-31T01:00:00.123Z'
    const { page } = await openLogs(() =>
      answer([
        log(1, {
          action: 'ADVANCE_STAGE',
          entityType: 'ROUND',
          before: {
            stage: { roundNo: null, stage: 'TOPIC_REVIEW' },
            stages: stages(planned, planned),
          },
          after: { stage: { roundNo: 1, stage: 'FILLING' }, stages: stages(advanced, advanced) },
        }),
      ]),
    )

    const change = '2027-01-01 09:00:00 → 2026-12-31 09:00:00'
    expect(column(page, '变更')).toEqual([
      '轮次（编号 5）\n阶段：出题与审核期 → 第 1 轮填报\n' +
        `时间窗出题与审核期结束：${change} 第 1 轮填报开始：${change}`,
    ])
    expect(page.findAll('summary').map((found) => found.text())).toEqual(['时间窗'])
  })

  it('修改轮次设置时只列出有变化的设置；增加一轮时调剂轮没有变化', async () => {
    const dual = (preferenceLimit: number) => ({ preferenceLimit, defaultApplicationLimit: 6 })
    const allocation = { preferenceLimit: 3, defaultApplicationLimit: null }
    const { page } = await openLogs(() =>
      answer([
        log(1, {
          entityType: 'BATCH',
          before: { rounds: [dual(3), allocation] },
          after: { rounds: [dual(2), allocation] },
        }),
        log(2, {
          entityType: 'BATCH',
          before: { rounds: [dual(2), allocation] },
          after: { rounds: [dual(2), dual(1), { ...allocation, defaultApplicationLimit: 9 }] },
        }),
      ]),
    )

    expect(column(page, '变更')).toEqual([
      '批次（编号 5）\n轮次设置：第 1 轮志愿个数上限：3 → 2',
      '批次（编号 5）\n轮次设置第 2 轮志愿个数上限：1 第 2 轮每题默认选报上限：6 ' +
        '调剂轮每题默认选报上限：— → 9',
    ])
  })

  it('页面不认识的操作、对象和阶段显示为代码，空的列表显示为“无”', async () => {
    const { page } = await openLogs(() =>
      answer([
        {
          ...log(1, {
            before: null,
            after: { stage: { roundNo: 1, stage: 'NEW_STAGE' }, shortMajors: [] },
          }),
          action: 'NEW_ACTION' as OperationLog['action'],
          entityType: 'NEW_ENTITY' as OperationLog['entityType'],
        },
      ]),
    )

    expect(column(page, '操作')).toEqual(['NEW_ACTION'])
    expect(column(page, '变更')).toEqual([
      'NEW_ENTITY（编号 5）\n阶段：第 1 轮NEW_STAGE\n名额不足的专业：无',
    ])
  })

  it('冻结调剂时显示运行摘要和与上次冻结的差异', async () => {
    const { page } = await openLogs(() =>
      answer([
        log(1, {
          action: 'FREEZE_ALLOCATION',
          entityType: 'ALLOCATION_RUN',
          before: { stage: 'PREF_CLOSED' },
          after: {
            stage: 'FROZEN',
            status: 'PLANNED',
            inputSha256: 'a'.repeat(64),
            inputDifference: {
              students: { added: [{ studentId: 3, majorId: 1 }] },
              preferences: { removed: [{ applicationId: 7, rank: 2 }] },
            },
          },
        }),
        log(2, {
          action: 'COMMIT_ALLOCATION',
          entityType: 'ALLOCATION_RUN',
          before: null,
          after: { preferences: 9, inputDifference: {} },
        }),
      ]),
    )

    expect(column(page, '变更')).toEqual([
      '调剂方案（编号 5）\n阶段：待冻结 → 已冻结\n状态：待提交\n' +
        `输入数据的摘要${'a'.repeat(64)}\n` +
        '与上次冻结的差异学生：增加 学生编号 3，专业 软件工程 志愿：减少 志愿编号 7，志愿序号 2',
      '调剂方案（编号 5）\n志愿命中：9\n与上次冻结的差异：没有变化',
    ])
  })

  it('学号、题目和页码保存在地址中，改变条件后回到第一页；题目来自链接，可以去掉', async () => {
    const { page, lists } = await openLogs(() => answer([log(1)]), '?topicId=5')
    expect(page.get('main form').text()).toContain('图像检索')

    await click(page.get('.el-pagination .btn-next'))
    expect(address()).toBe(`${PATH}?topicId=5&page=2`)
    await field(page, '学号').setValue(' 2023001 ')
    await page.get('main form').trigger('submit')
    await flushPromises()
    expect(address()).toBe(`${PATH}?studentNo=2023001&topicId=5`)
    await click(button(page, '不限题目'))
    expect(address()).toBe(`${PATH}?studentNo=2023001`)

    expect(lists()).toEqual([
      `${LIST}&topicId=5&page=1&size=20`,
      `${LIST}&topicId=5&page=2&size=20`,
      `${LIST}&studentNo=2023001&topicId=5&page=1&size=20`,
      `${LIST}&studentNo=2023001&page=1&size=20`,
    ])
    expect(page.get('main form').text()).not.toContain('图像检索')
  })

  it('没有符合条件的记录时说明，题目显示为编号', async () => {
    const { page } = await openLogs(() => answer([]), '?topicId=5')

    expect(page.get('main').text()).toContain('没有符合条件的记录')
    expect(page.get('main form').text()).toContain('编号 5')
  })

  it('较早条件的响应迟到时，不覆盖当前条件的结果', async () => {
    let respond!: (response: FakeResponse) => void
    const late = new Promise<FakeResponse>((resolve) => (respond = resolve))
    const answers = [answer([log(1)]), late, answer([log(3)])]
    const { page } = await openLogs(() => answers.shift()!, '?topicId=5')

    await click(page.get('.el-pagination .btn-next'))
    await click(button(page, '不限题目'))
    respond(answer([log(2)]))
    await flushPromises()

    expect(column(page, '时间')).toEqual(['2027-03-03 09:00:05'])
  })
})
