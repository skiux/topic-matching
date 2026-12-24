import { describe, expect, it } from 'vitest'
import type { DOMWrapper } from '@vue/test-utils'
import type { components } from '@/api/schema'
import type { StudentApplication, StudentApplications } from '@/api/studentApplications'
import { button, click, fakeServer, openApp, problem } from '@/__tests__/testApp'
import { allocationRound, focus, round } from './studentData'

type Page = DOMWrapper<Element>
type Saved = components['schemas']['ApplicationResponse']

const ORDER = '/api/student/rounds/1/application-order'

const application = (id: number, fields: Partial<StudentApplication> = {}): StudentApplication => ({
  id,
  roundNo: 1,
  topicId: id + 100,
  topicTitle: `题目 ${id}`,
  teacherName: '李老师',
  preferenceRank: id,
  status: 'SUBMITTED',
  reasonCode: null,
  reasonText: null,
  applyReason: null,
  submittedAt: '2027-03-08T01:00:00Z',
  ...fields,
})

/** The given applications as the choices 1, 2, 3 ... of the present round */
const submitted = (...ids: number[]): StudentApplications => ({
  round: round({ activeApplications: ids.length }),
  applications: ids.map((id, i) => application(id, { preferenceRank: i + 1 })),
})

/** The same as preferences for the allocation */
const preferences = (...ids: number[]): StudentApplications => ({
  round: allocationRound({ activeApplications: ids.length }),
  applications: ids.map((id, i) => application(id, { roundNo: 3, preferenceRank: i + 1 })),
})

/** What the server returns for one of them after a change */
const saved = (id: number, fields: Partial<Saved> = {}): Saved => ({
  id,
  roundId: 1,
  topicId: id + 100,
  preferenceRank: 1,
  status: 'SUBMITTED',
  applyReason: null,
  submittedAt: '2027-03-08T01:00:00Z',
  ...fields,
})

async function openApplications(
  get: () => StudentApplications,
  handlers: Parameters<typeof fakeServer>[0] = {},
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role: 'STUDENT' } }),
    'GET /api/student/applications': () => ({ status: 200, body: get() }),
    ...handlers,
  })
  const page = await openApp('/student/batches/7/applications')
  return {
    page,
    writes: () =>
      requests
        .filter(({ method }) => method !== 'GET')
        .map(({ url, body }) => ({ url, body: body && JSON.parse(body) })),
  }
}

const main = (page: Page) => page.get('main').text()
const row = (page: Page, text: string) =>
  page.findAll('tbody tr').find((found) => found.text().includes(text))!
/** The numbers and titles in the order on the page */
const choices = (page: Page) =>
  page.findAll('tbody tr').map((found) =>
    found
      .findAll('td')
      .slice(0, 2)
      .map((cell) => cell.text())
      .join(' '),
  )
const headings = (page: Page) => page.findAll('h2').map((found) => found.text())
const buttons = (page: Page) => page.findAll('main button').map((found) => found.text())
const isDisabled = (page: Page, text: string) => button(page, text).element.disabled

describe('我的志愿', () => {
  it('题目已撤下的志愿没有志愿序号，也不链接到题目：其余志愿重新编号，题目不再可见', async () => {
    const { page } = await openApplications(() => ({
      round: round(),
      applications: [
        application(1, { status: 'CANCELLED', reasonCode: 'TOPIC_WITHDRAWN' }),
        application(2, { preferenceRank: 1 }),
      ],
    }))

    expect(choices(page)).toEqual(['1 题目 2', '— 题目 1'])
    expect(row(page, '题目 1').find('a').exists()).toBe(false)
  })

  it('学生退出本批次时撤销的志愿没有志愿序号：恢复后重新填报的从 1 开始编号', async () => {
    const { page } = await openApplications(() => ({
      round: round(),
      applications: [
        application(1, { status: 'CANCELLED', reasonCode: 'STUDENT_EXCLUDED' }),
        application(2, { preferenceRank: 1 }),
      ],
    }))

    expect(choices(page)).toEqual(['1 题目 2', '— 题目 1'])
  })

  it('按轮次列出志愿的状态、教师的退回理由和申请理由，文本原样显示；已撤回的没有志愿序号', async () => {
    const { page } = await openApplications(() => ({
      round: round({ id: 2, roundNo: 2, activeApplications: 1 }),
      applications: [
        application(5, { roundNo: 2, preferenceRank: 1, applyReason: '第一行\n<b>第二行</b>' }),
        application(4, { roundNo: 2, preferenceRank: 1, status: 'WITHDRAWN' }),
        application(1, {
          status: 'RETURNED',
          reasonCode: 'TEACHER',
          reasonText: '<i>人数</i>已满',
        }),
        application(2, { status: 'RETURNED', reasonCode: 'PHASE_TIMEOUT' }),
      ],
    }))

    expect(main(page)).toContain('本轮已报志愿1 / 3')
    expect(
      page
        .findAll('section')
        .slice(1)
        .map((section) => ({
          title: section.get('h2').text(),
          rows: section.findAll('tbody tr').map((found) =>
            found
              .findAll('td')
              .slice(0, 4)
              .map((cell) => cell.text()),
          ),
        })),
    ).toEqual([
      {
        title: '第 2 轮',
        rows: [
          ['1', '题目 5申请理由：第一行\n<b>第二行</b>', '李老师', '已提交'],
          ['—', '题目 4', '李老师', '已撤回'],
        ],
      },
      {
        title: '第 1 轮',
        rows: [
          ['1', '题目 1', '李老师', '已退回教师退回退回理由：<i>人数</i>已满'],
          ['2', '题目 2', '李老师', '已退回教师未在本段处理'],
        ],
      },
    ])
    expect(row(page, '题目 1').get('a').attributes('href')).toBe('/student/topics/101?batch=7')
  })

  it('没有志愿时说明，并链接到可选题目', async () => {
    const { page } = await openApplications(() => submitted())

    expect(main(page)).toContain('还没有填报志愿')
    expect(page.get('main p a[href="/student/batches/7/topics"]').text()).toBe('浏览可选题目')
    expect(page.find('table').exists()).toBe(false)
  })

  it('第一轮填报开始前说明题目尚未发布', async () => {
    const { page } = await openApplications(() => ({ round: null, applications: [] }))

    expect(main(page)).toContain('题目尚未发布，第一轮填报开始后可以填报志愿')
    expect(main(page)).not.toContain('浏览可选题目')
    expect(page.find('table').exists()).toBe(false)
  })

  it('填报阶段说明分段处理的规则和第一志愿落空的后果，其他阶段不显示（AC-57）', async () => {
    const present = submitted(1)
    const { page } = await openApplications(() => present)
    expect(main(page)).toContain('第 1 分段只处理每个人的第一志愿，之后依次处理后面的志愿')
    expect(main(page)).toContain('后面的志愿可能已被他人的第一志愿占满')

    present.round = round({ stage: 'PROCESSING_1', unavailableReason: 'STAGE_CLOSED' })
    await focus()
    expect(main(page)).not.toContain('分段只处理')
  })

  it.each([
    ['FILLING', '本轮填报已截止，只能浏览'],
    ['PROCESSING_1', '现在不是填报阶段，只能浏览'],
  ] as const)('%s 阶段不能再修改时，说明“%s”，没有操作按钮（AC-57）', async (stage, text) => {
    const { page } = await openApplications(() => ({
      ...submitted(1, 2),
      round: round({ stage, unavailableReason: 'STAGE_CLOSED' }),
    }))

    expect(main(page)).toContain(text)
    expect(choices(page)).toEqual(['1 题目 1', '2 题目 2'])
    expect(buttons(page)).toEqual([])
  })

  it('报满 K 个志愿时提示，仍可以撤回和调整顺序（AC-58）', async () => {
    const { page } = await openApplications(() => ({
      ...submitted(1, 2, 3),
      round: round({ activeApplications: 3, unavailableReason: 'PREFERENCE_LIMIT_REACHED' }),
    }))

    expect(main(page)).toContain('本轮已报志愿3 / 3')
    expect(main(page)).toContain('已报满 3 个志愿')
    expect(isDisabled(page, '撤回')).toBe(false)
    expect(isDisabled(page, '下移')).toBe(false)
  })
})

describe('撤回', () => {
  it('确认后撤回，已报志愿数减少，后面的志愿前移（AC-28）', async () => {
    let present = submitted(1, 2)
    const { page, writes } = await openApplications(() => present, {
      'POST /api/student/applications/1/withdraw': () => {
        present = submitted(2)
        present.applications.push(application(1, { status: 'WITHDRAWN' }))
        return { status: 200, body: saved(1, { status: 'WITHDRAWN' }) }
      },
    })

    await click(button(row(page, '题目 1'), '撤回'))
    expect(page.get('.el-message-box').text()).toContain('选报名额可能已被他人占用')
    expect(writes()).toEqual([])
    await click(button(page, '确定'))

    expect(writes()).toEqual([{ url: '/api/student/applications/1/withdraw', body: null }])
    expect(main(page)).toContain('本轮已报志愿1 / 3')
    expect(choices(page)).toEqual(['1 题目 2', '— 题目 1'])
    expect(row(page, '题目 1').text()).toContain('已撤回')
    expect(row(page, '题目 1').find('button').exists()).toBe(false)
  })

  it('填报已截止而被拒绝时（409）提示原因，刷新后不能再操作（AC-28）', async () => {
    const present = submitted(1)
    const { page } = await openApplications(() => present, {
      'POST /api/student/applications/1/withdraw': () => {
        present.round = round({ unavailableReason: 'STAGE_CLOSED' })
        return problem(409, 'STAGE_CLOSED')
      },
    })

    await click(button(page, '撤回'))
    await click(button(page, '确定'))

    expect(page.get('.el-message').text()).toContain('当前阶段不允许此操作')
    expect(main(page)).toContain('本轮填报已截止，只能浏览')
    expect(buttons(page)).toEqual([])
  })
})

describe('志愿顺序', () => {
  it('上移和下移只改变页面，保存时用一次请求提交全部未撤回的志愿（AC-59）', async () => {
    let present = submitted(1, 2, 3)
    present.applications.push(application(4, { status: 'WITHDRAWN' }))
    const { page, writes } = await openApplications(() => present, {
      [`PUT ${ORDER}`]: ({ body }) => {
        const { applicationIds } = JSON.parse(body!)
        present = submitted(...applicationIds)
        return { status: 200, body: applicationIds.map((id: number) => saved(id)) }
      },
    })
    expect(isDisabled(row(page, '题目 1'), '上移')).toBe(true)
    expect(isDisabled(row(page, '题目 3'), '下移')).toBe(true)
    expect(isDisabled(page, '保存顺序')).toBe(true)

    await click(button(row(page, '题目 3'), '上移'))
    await click(button(row(page, '题目 1'), '下移'))
    expect(choices(page)).toEqual(['1 题目 3', '2 题目 1', '3 题目 2', '— 题目 4'])
    expect(writes()).toEqual([])
    await click(button(page, '保存顺序'))

    expect(writes()).toEqual([{ url: ORDER, body: { applicationIds: [3, 1, 2] } }])
    expect(choices(page)).toEqual(['1 题目 3', '2 题目 1', '3 题目 2'])
    expect(isDisabled(page, '保存顺序')).toBe(true)
  })

  it('用键盘上移时，焦点跟随移动的志愿', async () => {
    const { page } = await openApplications(() => submitted(1, 2, 3))
    const up = button(row(page, '题目 3'), '上移')

    up.element.focus()
    await click(up)

    expect(choices(page)[1]).toBe('2 题目 3')
    expect(document.activeElement).toBe(button(row(page, '题目 3'), '上移').element)

    await click(button(row(page, '题目 3'), '上移'))
    expect(choices(page)[0]).toBe('1 题目 3')
    expect(document.activeElement).toBe(button(row(page, '题目 3'), '下移').element)
  })

  it('有未保存的顺序时不能撤回，并说明原因；放弃修改后恢复（AC-59）', async () => {
    const { page } = await openApplications(() => submitted(1, 2))

    await click(button(page, '下移'))
    expect(isDisabled(page, '撤回')).toBe(true)
    expect(main(page)).toContain('请先保存或放弃，再撤回志愿')

    await click(button(page, '放弃修改'))
    expect(choices(page)).toEqual(['1 题目 1', '2 题目 2'])
    expect(isDisabled(page, '撤回')).toBe(false)
    expect(main(page)).not.toContain('请先保存或放弃')
  })

  it('重新获得焦点时，未保存的顺序不丢失；志愿有增减时显示服务器上的顺序（AC-59）', async () => {
    let present = submitted(1, 2)
    const { page } = await openApplications(() => present)

    await click(button(page, '下移'))
    await focus()
    expect(choices(page)).toEqual(['1 题目 2', '2 题目 1'])
    expect(isDisabled(page, '保存顺序')).toBe(false)

    present = submitted(1, 2, 3)
    await focus()
    expect(choices(page)).toEqual(['1 题目 1', '2 题目 2', '3 题目 3'])
    expect(isDisabled(page, '保存顺序')).toBe(true)
  })

  it('没有未保存的顺序时，重新获得焦点后显示在别处保存的顺序', async () => {
    let present = submitted(1, 2)
    const { page } = await openApplications(() => present)

    present = submitted(2, 1)
    await focus()

    expect(choices(page)).toEqual(['1 题目 2', '2 题目 1'])
    expect(isDisabled(page, '保存顺序')).toBe(true)
  })

  it('保存时志愿已有变化（409），提示原因并显示服务器上的顺序（AC-59）', async () => {
    let present = submitted(1, 2)
    const detail = '志愿已有变化，请刷新后重新排序'
    const { page } = await openApplications(() => present, {
      [`PUT ${ORDER}`]: () => {
        present = submitted(1, 3)
        return problem(409, 'INVALID_STATE_TRANSITION', { detail })
      },
    })

    await click(button(page, '下移'))
    await click(button(page, '保存顺序'))

    expect(page.get('.el-message').text()).toContain(detail)
    expect(choices(page)).toEqual(['1 题目 1', '2 题目 3'])
    expect(isDisabled(page, '保存顺序')).toBe(true)
  })

  it('保存时填报已截止（409），显示原来保存的顺序（AC-59）', async () => {
    const present = submitted(1, 2)
    const { page } = await openApplications(() => present, {
      [`PUT ${ORDER}`]: () => {
        present.round = round({ unavailableReason: 'STAGE_CLOSED' })
        return problem(409, 'STAGE_CLOSED')
      },
    })

    await click(button(page, '下移'))
    await click(button(page, '保存顺序'))

    expect(choices(page)).toEqual(['1 题目 1', '2 题目 2'])
    expect(buttons(page)).toEqual([])
  })
})

describe('调剂志愿', () => {
  it('可以调整顺序和撤回；填报结束后被拒绝（409），刷新后不能再修改（AC-64 ⑥）', async () => {
    let present = preferences(1, 2, 3)
    const order = '/api/student/rounds/3/application-order'
    const { page, writes } = await openApplications(() => present, {
      [`PUT ${order}`]: ({ body }) => {
        if (present.round!.stage === 'PREF_CLOSED') return problem(409, 'STAGE_CLOSED')
        const { applicationIds } = JSON.parse(body!)
        present = preferences(...applicationIds)
        return { status: 200, body: applicationIds.map((id: number) => saved(id, { roundId: 3 })) }
      },
      'POST /api/student/applications/1/withdraw': () => {
        present = preferences(3, 2)
        present.applications.push(application(1, { roundNo: 3, status: 'WITHDRAWN' }))
        return { status: 200, body: saved(1, { roundId: 3, status: 'WITHDRAWN' }) }
      },
    })

    await click(button(row(page, '题目 3'), '上移'))
    await click(button(row(page, '题目 3'), '上移'))
    await click(button(page, '保存顺序'))
    expect(choices(page)).toEqual(['1 题目 3', '2 题目 1', '3 题目 2'])
    await click(button(row(page, '题目 1'), '撤回'))
    await click(button(page, '确定'))

    expect(writes()).toEqual([
      { url: order, body: { applicationIds: [3, 1, 2] } },
      { url: '/api/student/applications/1/withdraw', body: null },
    ])
    expect(main(page)).toContain('已报调剂志愿2 / 3')
    expect(choices(page)).toEqual(['1 题目 3', '2 题目 2', '— 题目 1'])

    present.round = allocationRound({
      stage: 'PREF_CLOSED',
      stageEndAt: null,
      activeApplications: 2,
      unavailableReason: 'STAGE_CLOSED',
    })
    await click(button(row(page, '题目 2'), '上移'))
    await click(button(page, '保存顺序'))

    expect(page.get('.el-message').text()).toContain('当前阶段不允许此操作')
    expect(main(page)).toContain('调剂志愿填报已结束，等待调剂结果')
    expect(choices(page)).toEqual(['1 题目 3', '2 题目 2', '— 题目 1'])
    expect(buttons(page)).toEqual([])
  })

  it('说明调剂的规则，不说明分段处理；与双选轮的志愿分开列出', async () => {
    const present = preferences(5)
    present.applications.push(
      application(1, { roundNo: 2, status: 'RETURNED', reasonCode: 'TEACHER' }),
    )
    const { page } = await openApplications(() => present)

    expect(main(page)).toContain(
      '调剂按随机的顺序逐人处理。轮到您时，按您的志愿顺序取第一道还能分配的题目；' +
        '都不能分配时，从其他可分配的题目中随机抽取一道。',
    )
    expect(main(page)).not.toContain('教师分段处理志愿')
    expect(headings(page)).toEqual(['填报情况', '调剂志愿', '第 2 轮'])
  })

  it('调剂提交后显示命中和未命中的志愿（AC-17）', async () => {
    const { page } = await openApplications(() => ({
      round: allocationRound({
        stage: 'COMMITTED',
        stageEndAt: null,
        unavailableReason: 'STAGE_CLOSED',
      }),
      applications: [
        application(1, { roundNo: 3, status: 'CANCELLED', reasonCode: 'ALLOCATION_CLOSED' }),
        application(2, { roundNo: 3, status: 'CONFIRMED' }),
      ],
    }))

    expect(main(page)).toContain('调剂已结束')
    expect(headings(page)).toEqual(['填报情况', '调剂志愿'])
    expect(row(page, '题目 1').text()).toContain('已撤销调剂中未命中')
    expect(row(page, '题目 2').text()).toContain('已确认')
  })

  it.each([
    ['STUDENT_ALREADY_ADMITTED', 'PREF_FILLING', '您已匹配，只能浏览'],
    ['STAGE_CLOSED', 'PREF_CLOSED', '调剂志愿填报已结束，等待调剂结果'],
  ] as const)('因 %s 不能填报时（%s），没有志愿的学生只看到原因', async (reason, stage, text) => {
    const { page } = await openApplications(() => ({
      round: allocationRound({ stage, activeApplications: 0, unavailableReason: reason }),
      applications: [],
    }))

    expect(main(page)).toContain(text)
    expect(main(page)).toContain('没有填报志愿')
    expect(main(page)).not.toContain('还没有填报志愿')
    expect(main(page)).not.toContain('调剂按随机的顺序')
  })
})
