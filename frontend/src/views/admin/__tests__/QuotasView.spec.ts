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
import type { TeacherQuota } from '@/api/quotas'
import { inAllocationRound, inFirstRound, started } from './batchData'

type Page = DOMWrapper<Element>

const PATH = '/api/admin/batches/7/teacher-quotas'

const TEACHERS: TeacherQuota[] = [
  { teacherId: 1, teacherNo: 't01', name: '王老师', capacity: 5, occupied: 2, topicCapacity: 4 },
  { teacherId: 2, teacherNo: 't02', name: '李老师', capacity: 3, occupied: 0, topicCapacity: 1 },
  { teacherId: 3, teacherNo: 't03', name: '赵老师', capacity: null, occupied: 0, topicCapacity: 0 },
]

const STATISTICS = {
  teacherCapacity: 8,
  teacherOccupied: 2,
  topicCapacity: 5,
  topicOccupied: 2,
  freePlaces: 3,
  unmatched: 3,
  majors: [
    { majorId: 1, majorName: '软件工程', quota: 4, occupied: 2, freePlaces: 2, unmatched: 1 },
    { majorId: 2, majorName: '网络工程', quota: 3, occupied: 0, freePlaces: 0, unmatched: 2 },
  ],
}

async function openQuotas(
  put: () => FakeResponse = () => ({ status: 200, body: [] }),
  batch: () => BatchDetails = started,
  teachers: () => TeacherQuota[] = () => TEACHERS,
  statistics = STATISTICS,
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: batch() }),
    'GET /api/admin/batches/7/quota-statistics': () => ({ status: 200, body: statistics }),
    [`GET ${PATH}`]: () => ({ status: 200, body: { items: teachers(), total: 45 } }),
    [`PUT ${PATH}`]: put,
  })
  const page = await openApp('/admin/batches/7/quotas')
  return {
    page,
    urls: (part: string) => requests.map(({ url }) => url).filter((url) => url.includes(part)),
    writes: () =>
      requests.filter(({ method }) => method === 'PUT').map(({ body }) => JSON.parse(body!)),
  }
}

const quota = (page: Page, name: string) =>
  page.get<HTMLInputElement>(`input[aria-label="${name}的名额"]`)

/** The names and values of the figures, for example 已占用 2 */
const figures = (page: Page) =>
  page.findAll('main dl > div').map((figure) =>
    figure
      .findAll('dt, dd')
      .map((part) => part.text())
      .join(' '),
  )

const row = (page: Page, text: string) =>
  page.findAll('tbody tr').find((found) => found.text().includes(text))!

describe('供需', () => {
  it('显示总量和各专业的余量与未匹配人数，标出不足的', async () => {
    const { page } = await openQuotas()
    const cells = (text: string) =>
      row(page, text)
        .findAll('td')
        .map((cell) => cell.text())

    expect(figures(page)).toEqual([
      '题目容量 5',
      '已占用 2',
      '可录余量 3',
      '未匹配人数 3',
      '供需 足够',
      '名额合计 8',
      '已占用 2',
    ])
    expect(cells('软件工程')).toEqual(['软件工程', '4', '2', '2', '1', '足够'])
    expect(cells('网络工程')).toEqual(['网络工程', '3', '0', '0', '2', '不足 2'])
  })

  it('总量不足时标出缺少的数量', async () => {
    const { page } = await openQuotas(undefined, undefined, undefined, {
      ...STATISTICS,
      unmatched: 5,
    })

    expect(figures(page)).toContain('供需 不足 2')
    expect(page.get('main dd.danger').text()).toBe('不足 2')
  })

  it('说明配额是上限，各专业配额之和可以大于题目容量', async () => {
    const { page } = await openQuotas()

    expect(page.text()).toContain('配额是上限，各专业配额之和可以大于题目容量')
  })
})

describe('教师名额', () => {
  it('一次保存多个修改过的名额，包括首次设置；保存后刷新名额和供需', async () => {
    let teachers = TEACHERS
    const { page, writes, urls } = await openQuotas(
      () => {
        teachers = [
          TEACHERS[0]!,
          { ...TEACHERS[1]!, capacity: 6 },
          { ...TEACHERS[2]!, capacity: 2 },
        ]
        return { status: 200, body: teachers.slice(1) }
      },
      started,
      () => teachers,
    )
    expect(button(page, '保存名额').element.disabled).toBe(true)
    expect(quota(page, '赵老师').attributes('placeholder')).toBe('未设置')

    await quota(page, '李老师').setValue('6')
    await quota(page, '赵老师').setValue('2')
    await click(button(page, '保存名额'))

    expect(writes()).toEqual([
      {
        quotas: [
          { teacherId: 2, capacity: 6 },
          { teacherId: 3, capacity: 2 },
        ],
      },
    ])
    expect(urls('quota-statistics')).toHaveLength(2)
    expect(quota(page, '赵老师').element.value).toBe('2')
    expect(button(page, '保存名额').element.disabled).toBe(true)
  })

  it('服务器拒绝时，原因显示在对应的行，修改保留', async () => {
    const reason = '教师名额不能低于名下有效题目的容量之和（1）'
    const { page, urls } = await openQuotas(() =>
      problem(409, 'QUOTA_SUM_EXCEEDED', {
        title: '教师题目的容量之和超过名额',
        detail: '教师题目的容量之和超过名额',
        errors: [{ field: 'quotas[1].capacity', reason }],
      }),
    )

    await quota(page, '王老师').setValue('4')
    await quota(page, '李老师').setValue('0')
    await click(button(page, '保存名额'))

    expect(row(page, '李老师').text()).toContain(reason)
    expect(row(page, '王老师').text()).not.toContain(reason)
    expect(quota(page, '李老师').element.value).toBe('0')
    expect(urls('teacher-quotas?')).toHaveLength(2)
  })

  it('改回原值后，不再显示被拒绝的原因', async () => {
    const reason = '名额不能低于已占用的数量（2）'
    const { page } = await openQuotas(() =>
      problem(409, 'CAPACITY_BELOW_OCCUPIED', {
        errors: [{ field: 'quotas[0].capacity', reason }],
      }),
    )
    await quota(page, '王老师').setValue('1')
    await click(button(page, '保存名额'))
    expect(row(page, '王老师').text()).toContain(reason)

    await quota(page, '王老师').setValue('5')

    expect(row(page, '王老师').text()).not.toContain(reason)
  })

  it('按工号或姓名查询，在服务端分页；有未保存的修改时须先保存或放弃', async () => {
    const { page, urls } = await openQuotas()

    await field(page, '工号或姓名包含').setValue(' t0 ')
    await click(button(page, '查询'))
    await click(page.get('.el-pagination .btn-next'))
    expect(urls('teacher-quotas?')).toEqual([
      `${PATH}?page=1&size=20`,
      `${PATH}?keyword=t0&page=1&size=20`,
      `${PATH}?keyword=t0&page=2&size=20`,
    ])

    await quota(page, '王老师').setValue('9')
    expect(button(page, '查询').element.disabled).toBe(true)
    expect(page.text()).toContain('有未保存的修改，请先保存或放弃')

    await click(button(page, '放弃修改'))
    expect(quota(page, '王老师').element.value).toBe('5')
    expect(button(page, '查询').element.disabled).toBe(false)
  })

  it('轮次进行中调减被拒绝时（409）显示原因，页面说明这一规则', async () => {
    const { page } = await openQuotas(
      () =>
        problem(409, 'STAGE_CLOSED', {
          errors: [{ field: 'quotas[0].capacity', reason: '轮次进行中不能调减教师名额' }],
        }),
      () => inFirstRound('FILLING'),
    )
    expect(page.text()).toContain('轮次进行中只能调增')

    await quota(page, '王老师').setValue('4')
    await click(button(page, '保存名额'))

    await vi.waitFor(() =>
      expect(row(page, '王老师').text()).toContain('轮次进行中不能调减教师名额'),
    )
    expect(page.get('[role="alert"]').text()).toContain('当前阶段不允许此操作')
  })

  it('修改期间调剂被冻结时（409）说明原因，不能再保存，可以放弃修改', async () => {
    let batch = inAllocationRound('PREF_CLOSED')
    const { page } = await openQuotas(
      () => {
        batch = inAllocationRound('FROZEN')
        return problem(409, 'ALLOCATION_FROZEN')
      },
      () => batch,
    )

    await quota(page, '王老师').setValue('9')
    await click(button(page, '保存名额'))

    expect(page.get('main').text()).toContain('调剂冻结期间不能修改')
    expect(page.get('main').text()).toContain('有未保存的修改，请先放弃')
    expect(button(page, '保存名额').element.disabled).toBe(true)
    expect(button(page, '查询').element.disabled).toBe(true)

    await click(button(page, '放弃修改'))
    expect(quota(page, '王老师').element.value).toBe('5')
    expect(button(page, '查询').element.disabled).toBe(false)
    expect(page.get('main').text()).not.toContain('保存名额')
  })

  it('批次结束后不能修改，并说明原因', async () => {
    const { page } = await openQuotas(undefined, () => ({ ...started(), status: 'CLOSED' }))

    expect(quota(page, '王老师').element.disabled).toBe(true)
    expect(page.text()).toContain('批次已结束，不能再修改')
  })
})
