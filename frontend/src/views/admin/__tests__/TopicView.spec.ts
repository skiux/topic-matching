import { describe, expect, it, vi } from 'vitest'
import type { DOMWrapper } from '@vue/test-utils'
import {
  button,
  click,
  fakeServer,
  field,
  openApp,
  problem,
  type FakeResponse,
} from '@/__tests__/testApp'
import type { BatchDetails } from '@/api/batches'
import type { TopicQuotas } from '@/api/quotas'
import type { AdminTopic } from '@/api/topics'
import { inFirstRound, started } from './batchData'

type Page = DOMWrapper<Element>
type Topic = AdminTopic['topic']

const TOPIC: Topic = {
  id: 5,
  title: '图像检索',
  topicType: '应用研究',
  topicSource: '科研项目',
  content: '第一行\n<b>第二行</b>',
  requirements: '熟悉 Python',
  eligibleMajors: [
    { id: 1, name: '软件工程' },
    { id: 2, name: '网络工程' },
  ],
  capacity: 3,
  occupied: 0,
  reviewStatus: 'APPROVED',
  reviewComment: '请补充参考文献',
}

const quotas = (): TopicQuotas => ({
  topicId: 5,
  capacity: 3,
  occupied: 0,
  majors: [
    {
      majorId: 1,
      majorName: '软件工程',
      calculatedQuota: 2,
      overrideQuota: null,
      overrideReason: null,
      effectiveQuota: 2,
      occupied: 1,
    },
    {
      majorId: 2,
      majorName: '网络工程',
      calculatedQuota: 2,
      overrideQuota: 3,
      overrideReason: '小专业',
      effectiveQuota: 3,
      occupied: 0,
    },
  ],
  rounds: [
    { roundId: 1, roundNo: 1, type: 'DUAL_SELECTION', applicationLimit: 6, activeCount: 0 },
    { roundId: 2, roundNo: 2, type: 'ALLOCATION', applicationLimit: null, activeCount: 0 },
  ],
})

/** @param topic called for every GET of the topic */
async function openTopic(
  topic: () => Partial<Topic> = () => ({}),
  handlers: Record<string, () => FakeResponse> = {},
  batch: () => BatchDetails = started,
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: batch() }),
    'GET /api/admin/topics/5': () => ({
      status: 200,
      body: {
        batchId: 7,
        teacherId: 1,
        teacherNo: 't01',
        teacherName: '王老师',
        topic: { ...TOPIC, ...topic() },
      },
    }),
    'GET /api/admin/topics/5/quotas': () => ({ status: 200, body: quotas() }),
    ...handlers,
  })
  const page = await openApp('/admin/topics/5')
  return {
    page,
    writes: () =>
      requests
        .filter(({ method }) => method !== 'GET')
        .map(({ url, body }) => ({ url, body: body && JSON.parse(body) })),
  }
}

const override = (page: Page, major: string) =>
  page.get<HTMLInputElement>(`input[aria-label="${major}的覆盖值"]`)

/** The code of the status is only shown when the administrator points at it */
const statusCode = (page: Page) => page.get('.el-descriptions .el-tag').attributes('title')

const row = (page: Page, text: string) =>
  page.findAll('.el-table tbody tr').find((found) => found.text().includes(text))!

/** The form of a round: its only input is the limit */
const round = (page: Page, no: number) =>
  page.findAll('form').find((form) => form.text().startsWith(`第 ${no} 轮`))!

it('显示题目的全部字段，教师填写的内容只作为文字显示；导航标出“题目”', async () => {
  const { page } = await openTopic()
  expect(page.findAll('main nav [aria-current]').map((link) => link.text())).toEqual(['题目'])

  for (const text of [
    '王老师（t01）',
    '已通过',
    '应用研究',
    '科研项目',
    '软件工程、网络工程',
    '<b>第二行</b>',
    '熟悉 Python',
    '请补充参考文献',
  ]) {
    expect(page.get('.el-descriptions').text()).toContain(text)
  }
  expect(statusCode(page)).toBe('APPROVED')
  expect(page.get('nav[aria-label="主导航"] [aria-current]').text()).toBe('批次')
  const history = page.findAll('main a').find((link) => link.text() === '本题的流水')!
  expect(history.attributes('href')).toBe('/admin/batches/7/logs?topicId=5')
})

describe('审核', () => {
  it.each([
    ['通过', 'APPROVE', 'APPROVED', ' 可以 ', { decision: 'APPROVE', comment: '可以' }],
    ['退回', 'RETURN', 'RETURNED', '', { decision: 'RETURN' }],
  ] as const)('%s（%s），审核意见可以不填（AC-03）', async (text, _, after, comment, body) => {
    let status: Topic['reviewStatus'] = 'PENDING_REVIEW'
    const { page, writes } = await openTopic(() => ({ reviewStatus: status }), {
      'POST /api/admin/topics/5/review': () => {
        status = after
        return { status: 200, body: {} }
      },
    })

    await field(page, '审核意见（可以不填）').setValue(comment)
    await click(button(page, text))

    expect(writes()).toEqual([{ url: '/api/admin/topics/5/review', body }])
    expect(statusCode(page)).toBe(after)
    expect(page.findAll('h2').map((found) => found.text())).not.toContain('审核')
  })

  it('超过教师名额而被拒绝时显示服务器的原因', async () => {
    const detail = '该教师题目的容量之和（6）将超过教师名额（5）'
    const { page } = await openTopic(() => ({ reviewStatus: 'PENDING_REVIEW' }), {
      'POST /api/admin/topics/5/review': () => problem(409, 'QUOTA_SUM_EXCEEDED', { detail }),
    })

    await click(button(page, '通过'))

    expect(page.get('.el-message').text()).toContain(detail)
  })
})

describe('撤下', () => {
  it('确认时说明已提交的志愿会被取消', async () => {
    let status: Topic['reviewStatus'] = 'APPROVED'
    const { page, writes } = await openTopic(() => ({ reviewStatus: status }), {
      'POST /api/admin/topics/5/withdraw': () => {
        status = 'WITHDRAWN'
        return { status: 200, body: {} }
      },
    })

    await click(button(page, '撤下题目'))
    expect(page.get('.el-message-box').text()).toContain('题目上已提交的志愿会被取消')
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes().map(({ url }) => url)).toEqual(['/api/admin/topics/5/withdraw'])
    expect(page.get('.el-descriptions').text()).toContain('已撤下')
    expect(statusCode(page)).toBe('WITHDRAWN')
    expect(page.get('main').text()).not.toContain('撤下题目')
  })

  it('题目上有录取时不能撤下，并说明原因', async () => {
    const { page } = await openTopic(() => ({ occupied: 1 }))

    expect(button(page, '撤下题目').element.disabled).toBe(true)
    expect(page.text()).toContain('题目上有录取，须先解除录取')
  })
})

it('批次结束后不能修改，在页面顶部说明一次原因', async () => {
  const { page } = await openTopic(undefined, {}, () => ({ ...started(), status: 'CLOSED' }))

  expect(page.get('main > .el-alert').text()).toBe('批次已结束，不能再修改')
  expect(field(page, '容量').element.disabled).toBe(true)
  expect(override(page, '软件工程').element.disabled).toBe(true)
  expect(page.get('main').text()).not.toContain('撤下题目')
})

describe('容量', () => {
  it('修改后保存', async () => {
    const { page, writes } = await openTopic(undefined, {
      'PUT /api/admin/topics/5/capacity': () => ({ status: 200, body: quotas() }),
    })
    expect(button(page, '保存容量').element.disabled).toBe(true)

    await field(page, '容量').setValue('4')
    await click(button(page, '保存容量'))

    expect(writes()).toEqual([{ url: '/api/admin/topics/5/capacity', body: { capacity: 4 } }])
  })

  it('轮次进行中调减被拒绝时显示原因，页面说明这一规则', async () => {
    const detail = '轮次进行中不能调减题目容量'
    const { page } = await openTopic(
      undefined,
      { 'PUT /api/admin/topics/5/capacity': () => problem(409, 'STAGE_CLOSED', { detail }) },
      () => inFirstRound('FILLING'),
    )
    expect(page.text()).toContain('轮次进行中只能调增')

    await field(page, '容量').setValue('2')
    await click(button(page, '保存容量'))

    expect(page.get('.el-message').text()).toContain(detail)
  })

  it('改回原值后，不再显示被拒绝的原因；清空时恢复原值', async () => {
    const { page } = await openTopic(undefined, {
      'PUT /api/admin/topics/5/capacity': () =>
        problem(400, 'VALIDATION_FAILED', {
          errors: [{ field: 'capacity', reason: '格式不正确' }],
        }),
    })
    await field(page, '容量').setValue('99999999999')
    await click(button(page, '保存容量'))
    await vi.waitFor(() => expect(page.get('main').text()).toContain('格式不正确'))

    await field(page, '容量').setValue('')
    await field(page, '容量').trigger('change')

    expect(field(page, '容量').element.value).toBe('3')
    await vi.waitFor(() => expect(page.get('main').text()).not.toContain('格式不正确'))
    expect(button(page, '保存容量').element.disabled).toBe(true)
  })

  it('草稿不能调整容量，也还没有专业配额，并说明原因', async () => {
    const { page } = await openTopic(() => ({ reviewStatus: 'DRAFT' }))

    expect(field(page, '容量').element.disabled).toBe(true)
    expect(page.text()).toContain('只有待审核和已通过的题目可以调整容量')
    expect(page.text()).toContain('只有已通过的题目有专业配额和选报上限')
  })
})

describe('专业配额', () => {
  it('显示计算值、覆盖值及其原因、有效值和占用，并说明配额是上限', async () => {
    const { page } = await openTopic()
    const cells = row(page, '网络工程').findAll('td')

    expect(override(page, '软件工程').element.value).toBe('')
    expect(override(page, '网络工程').element.value).toBe('3')
    expect([1, 3, 4, 5].map((i) => cells[i]!.text())).toEqual(['2', '3', '0', '小专业'])
    expect(page.text()).toContain('配额是上限，各专业配额之和可以大于题目容量')
  })

  it('覆盖或取消覆盖须填原因，只提交修改过的专业（AC-27）', async () => {
    const { page, writes } = await openTopic(undefined, {
      'PUT /api/admin/topics/5/major-quotas': () => ({ status: 200, body: quotas() }),
    })

    expect(page.get('main').text()).not.toContain('保存配额')
    await override(page, '网络工程').setValue('')
    await click(button(page, '保存配额'))
    expect(writes()).toHaveLength(0)
    await field(page, '修改的原因').setValue('恢复计算值')
    await click(button(page, '保存配额'))

    expect(writes()).toEqual([
      {
        url: '/api/admin/topics/5/major-quotas',
        body: { overrides: [{ majorId: 2, overrideQuota: null }], reason: '恢复计算值' },
      },
    ])
  })

  it('覆盖值低于已占用而被拒绝时，原因显示在对应的行（AC-27）', async () => {
    const reason = '专业配额不能低于已占用的数量（1）'
    const { page } = await openTopic(undefined, {
      'PUT /api/admin/topics/5/major-quotas': () =>
        problem(409, 'CAPACITY_BELOW_OCCUPIED', {
          errors: [{ field: 'overrides[0].overrideQuota', reason }],
        }),
    })

    await override(page, '软件工程').setValue('0')
    await field(page, '修改的原因').setValue('调整')
    await click(button(page, '保存配额'))

    expect(row(page, '软件工程').text()).toContain(reason)
    expect(override(page, '软件工程').element.value).toBe('0')

    await override(page, '软件工程').setValue('')
    expect(row(page, '软件工程').text()).not.toContain(reason)
  })

  it('没有修改时按回车不发送请求；放弃修改后，原因不留给下一次修改', async () => {
    const { page, writes } = await openTopic()
    await page.get('main form:has(table)').trigger('submit')
    expect(writes()).toEqual([])

    await override(page, '软件工程').setValue('1')
    await field(page, '修改的原因').setValue('写错了')
    await click(button(page, '放弃修改'))
    await override(page, '网络工程').setValue('1')

    expect(field(page, '修改的原因').element.value).toBe('')
  })
})

describe('选报上限', () => {
  it('按轮保存；调剂轮没有设置时取参与学生人数', async () => {
    const { page, writes } = await openTopic(undefined, {
      'PUT /api/admin/rounds/2/topic-limits': () => ({ status: 200, body: [] }),
    })
    const input = round(page, 2).get('input')
    expect(input.attributes('placeholder')).toBe('参与学生人数')

    await input.setValue('8')
    await click(button(round(page, 2), '保存上限'))

    expect(writes()).toEqual([
      {
        url: '/api/admin/rounds/2/topic-limits',
        body: { limits: [{ topicId: 5, applicationLimit: 8 }] },
      },
    ])
  })

  it('已保存的上限不能清空，清空后恢复原值', async () => {
    const saved = quotas()
    saved.rounds[1]!.applicationLimit = 5
    const { page } = await openTopic(undefined, {
      'GET /api/admin/topics/5/quotas': () => ({ status: 200, body: saved }),
    })
    const input = round(page, 2).get<HTMLInputElement>('input')

    await input.setValue('')
    await input.trigger('change')

    expect(input.element.value).toBe('5')
  })

  it('已开始的轮次不能修改，并说明原因', async () => {
    const { page } = await openTopic(undefined, {}, () => inFirstRound('PROCESSING_1'))

    expect(round(page, 1).get<HTMLInputElement>('input').element.disabled).toBe(true)
    expect(round(page, 1).text()).toContain('本轮填报已经开始，不能再修改')
    expect(round(page, 2).get<HTMLInputElement>('input').element.disabled).toBe(false)
  })

  it('服务器拒绝时，原因显示在字段旁', async () => {
    const { page } = await openTopic(undefined, {
      'PUT /api/admin/rounds/1/topic-limits': () =>
        problem(400, 'VALIDATION_FAILED', {
          errors: [
            { field: 'limits[0].applicationLimit', reason: '第一轮的每题选报上限不能超过 6' },
          ],
        }),
    })

    await round(page, 1).get('input').setValue('5')
    await click(button(round(page, 1), '保存上限'))

    await vi.waitFor(() => expect(round(page, 1).text()).toContain('不能超过 6'))
  })
})
