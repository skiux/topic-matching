import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import {
  button,
  click,
  fakeServer,
  field,
  openApp,
  problem,
  type FakeResponse,
} from '@/__tests__/testApp'
import type { AdvancePreview, BatchDetails } from '@/api/batches'
import { draft, inAllocationRound, inFirstRound, started } from './batchData'

type Page = DOMWrapper<Element>

const PUT = 'PUT /api/admin/batches/7/rounds'
const START = 'POST /api/admin/batches/7/start'

/** @param get called for every GET of the batch */
async function openBatch(
  get: () => BatchDetails,
  handlers: Record<string, () => FakeResponse | Promise<FakeResponse>> = {},
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: get() }),
    ...handlers,
  })
  const page = await openApp('/admin/batches/7')
  return { page, writes: () => requests.filter(({ method }) => method !== 'GET') }
}

const time = (page: Page, label: string) =>
  page.get<HTMLInputElement>(`input[aria-label="${label}"]`)

/** The text of the status in the head and its code */
const status = (page: Page) => {
  const tag = page.get('h1 + .el-tag')
  return [tag.text(), tag.attributes('title')]
}

/** The texts of the table of time windows; an input has none */
const rowTexts = (page: Page) =>
  page.findAll('table tbody tr').map((row) => row.findAll('td').map((cell) => cell.text()))

const FILLING_END = '第 1 轮填报的结束时间'

/** The radio buttons of the number of rounds, of K of each round and of the allocation round */
const radio = (page: Page, group: number, value: number) =>
  page.findAll('[role="radiogroup"]')[group]!.get<HTMLInputElement>(`input[value="${value}"]`)

const limits = (page: Page) => page.findAll<HTMLInputElement>('fieldset input[type="number"]')

async function submit(page: Page, form: number) {
  await page.findAll('form')[form]!.trigger('submit')
  await flushPromises()
}

// Before the stages of the test data end
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: Date.parse('2026-12-30T00:00:00Z') })
})
afterEach(() => vi.useRealTimers())

describe('批次页面', () => {
  afterEach(() => vi.unstubAllEnvs())

  it.each(['UTC', 'America/Los_Angeles'])(
    '浏览器时区为 %s 时，时间窗的显示和输入都按 Asia/Shanghai',
    async (zone) => {
      vi.stubEnv('TZ', zone)
      const batch = draft()
      // Los Angeles has no 02:30 on this day; an instant with seconds comes from an early advance
      batch.stages[4]!.endAt = '2027-03-13T18:30:00Z'
      batch.stages[3]!.endAt = '2027-01-08T00:59:59.123Z'
      const { page, writes } = await openBatch(() => batch, {
        [PUT]: () => ({ status: 200, body: batch }),
      })
      expect(time(page, FILLING_END).element.value).toBe('2027-01-04T09:00')
      expect(time(page, '第 2 轮调剂志愿填报的结束时间').element.value).toBe('2027-03-14T02:30')

      await time(page, FILLING_END).setValue('2027-01-03T18:00')
      // Not submit(), which leaves out the check of the browser for empty required fields
      await click(button(page, '保存时间窗'))

      const stages = batch.stages.map((window) => ({ ...window }))
      stages[1]!.endAt = '2027-01-03T10:00:00Z'
      expect(JSON.parse(writes()[0]!.body!)).toEqual({
        dualSelectionRounds: [{ preferenceLimit: 1, defaultApplicationLimit: 6 }],
        allocationRound: { preferenceLimit: 3, defaultApplicationLimit: null },
        stages,
      })
    },
  )

  it('修改轮次设置时不提交时间窗，保存后显示服务器重新生成的时间窗', async () => {
    const changed = draft()
    changed.rounds[0]!.preferenceLimit = 2
    changed.stages.splice(3, 0, {
      roundNo: 1,
      stage: 'PROCESSING_2',
      startAt: '2027-01-06T01:00:00Z',
      endAt: '2027-01-08T01:00:00Z',
    })
    const { page, writes } = await openBatch(draft, {
      [PUT]: () => ({ status: 200, body: changed }),
    })

    await radio(page, 1, 2).setValue()
    await limits(page)[0]!.setValue('4')
    await limits(page)[1]!.setValue('8')
    expect(time(page, FILLING_END).element.disabled).toBe(true)
    expect(button(page, '启动批次').element.disabled).toBe(true)
    expect(page.text()).toContain('轮次设置有未保存的修改')
    await submit(page, 0)

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      dualSelectionRounds: [{ preferenceLimit: 2, defaultApplicationLimit: 4 }],
      allocationRound: { preferenceLimit: 3, defaultApplicationLimit: 8 },
    })
    expect(page.text()).toContain('第 1 轮第 2 处理分段')
    expect(time(page, FILLING_END).element.disabled).toBe(false)
    expect(page.text()).not.toContain('未保存的修改')
  })

  it('增加的双选轮取默认值，清空调剂轮的选报上限表示取参与学生人数', async () => {
    const batch = draft()
    batch.rounds[1]!.defaultApplicationLimit = 5
    const { page, writes } = await openBatch(() => batch, {
      [PUT]: () => ({ status: 200, body: batch }),
    })

    await radio(page, 0, 2).setValue()
    await limits(page)[2]!.setValue('')
    await submit(page, 0)

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      dualSelectionRounds: [
        { preferenceLimit: 1, defaultApplicationLimit: 6 },
        { preferenceLimit: 3, defaultApplicationLimit: 6 },
      ],
      allocationRound: { preferenceLimit: 3, defaultApplicationLimit: null },
    })
  })

  it('放弃修改后恢复已保存的内容', async () => {
    const { page, writes } = await openBatch(draft)
    await time(page, FILLING_END).setValue('2027-01-03T18:00')
    expect(radio(page, 1, 1).element.disabled).toBe(true)

    await page.findAll('form')[1]!.findAll('button')[1]!.trigger('click')

    expect(time(page, FILLING_END).element.value).toBe('2027-01-04T09:00')
    expect(radio(page, 1, 1).element.disabled).toBe(false)
    expect(writes()).toHaveLength(0)
  })

  it('把时间改回原值后，不再算作未保存的修改', async () => {
    const { page } = await openBatch(draft)

    await time(page, FILLING_END).setValue('2027-01-03T18:00')
    expect(page.text()).toContain('时间窗有未保存的修改')
    await time(page, FILLING_END).setValue('2027-01-04T09:00')
    expect(page.text()).not.toContain('未保存的修改')
  })

  it('时间窗不合法时显示服务器给出的原因，保留输入（AC-01）', async () => {
    const detail = '第 1 轮填报的开始时间须早于结束时间'
    const { page } = await openBatch(draft, {
      [PUT]: () => problem(400, 'VALIDATION_FAILED', { title: '请求参数不合法', detail }),
    })

    await time(page, FILLING_END).setValue('2026-12-31T09:00')
    await submit(page, 1)

    expect(page.get('[role="alert"]').text()).toContain(detail)
    expect(time(page, FILLING_END).element.value).toBe('2026-12-31T09:00')
  })

  it('没有填完整的时间按字段提示', async () => {
    const errors = [{ field: 'stages[1].endAt', reason: '不能为 null' }]
    const { page } = await openBatch(draft, {
      [PUT]: () => problem(400, 'VALIDATION_FAILED', { errors }),
    })

    await time(page, FILLING_END).setValue('')
    await submit(page, 1)

    expect(page.findAll('table tbody tr')[1]!.text()).toContain('不能为 null')
  })

  it('确认后启动，显示当前阶段和截止时间；请求返回前按钮不可用', async () => {
    let respond = (_response: FakeResponse) => {}
    const { page, writes } = await openBatch(draft, {
      [START]: () => new Promise<FakeResponse>((resolve) => (respond = resolve)),
    })
    expect(status(page)).toEqual(['草稿', 'DRAFT'])

    await button(page, '启动批次').trigger('click')
    await flushPromises()
    expect(page.get('[role="dialog"]').text()).toContain('2026-12-25 09:00 至 2027-01-01 09:00')
    expect(writes()).toHaveLength(0)
    await button(page, '确定').trigger('click')
    await flushPromises()
    expect(button(page, '启动批次').element.disabled).toBe(true)
    respond({ status: 200, body: started() })
    await flushPromises()

    expect(status(page)).toEqual(['进行中', 'IN_PROGRESS'])
    expect(page.text()).toMatch(/当前阶段：出题与审核期\s*2027-01-01 09:00（北京时间）截止/)
    expect(page.text()).not.toContain('启动批次')
  })

  it('早于原定时间启动时，说明出题与审核期提前开始（FR-01）', async () => {
    vi.setSystemTime('2026-12-20T00:00:00Z')
    const { page } = await openBatch(draft)

    await button(page, '启动批次').trigger('click')
    await flushPromises()

    expect(page.get('[role="dialog"]').text()).toContain(
      '原定 2026-12-25 09:00 开始，现在提前开始，2027-01-01 09:00 截止',
    )
  })

  it('取消确认时不启动', async () => {
    const { page, writes } = await openBatch(draft)

    await button(page, '启动批次').trigger('click')
    await flushPromises()
    await button(page, '取消').trigger('click')
    await flushPromises()

    expect(writes()).toHaveLength(0)
    expect(button(page, '启动批次').element.disabled).toBe(false)
  })

  it('返回 409 时提示原因并重新加载', async () => {
    let batch = draft()
    const detail = '出题与审核期已经开始，不能再修改时间窗'
    const { page } = await openBatch(() => batch, {
      [PUT]: () => problem(409, 'STAGE_CLOSED', { title: '当前阶段不允许此操作', detail }),
    })

    await time(page, '出题与审核期的结束时间').setValue('2026-12-31T09:00')
    batch = started()
    await submit(page, 1)

    expect(page.get('[role="alert"]').text()).toContain(detail)
    expect(status(page)).toEqual(['进行中', 'IN_PROGRESS'])
    expect(rowTexts(page)[0]).toEqual(['出题与审核期', '2026-12-25 09:00', '2027-01-01 09:00'])
  })
})

describe('批次的进度', () => {
  it.each([
    ['草稿', draft, '未开始 未开始 未开始 未开始 未开始', undefined],
    ['出题与审核期', started, '进行中 未开始 未开始 未开始 未开始', '出题与审核'],
    ['第一轮填报', () => inFirstRound('FILLING'), '已完成 填报 未开始 未开始 未开始', '第 1 轮'],
    [
      '调剂跳过后',
      () => inAllocationRound('SKIPPED'),
      '已完成 已完成 已跳过 进行中 未开始',
      '人工兜底',
    ],
    [
      '结束后',
      () => ({ ...inAllocationRound('COMMITTED'), status: 'CLOSED', currentStage: null }),
      '已完成 已完成 已完成 已完成 已完成',
      undefined,
    ],
  ] as [string, () => BatchDetails, string, string | undefined][])(
    '%s：标出已完成、当前和未开始的部分',
    async (_, get, states, present) => {
      const { page } = await openBatch(get)

      const texts = (part: string) => page.findAll(part).map((found) => found.text())
      expect(texts('.el-step__title')).toEqual([
        '出题与审核',
        '第 1 轮',
        '调剂',
        '人工兜底',
        '结束',
      ])
      expect(texts('.el-step__description').join(' ')).toBe(states)
      expect(texts('[aria-current="step"] .el-step__title')).toEqual(present ? [present] : [])
    },
  )
})

describe('推进到第一轮填报', () => {
  const ADVANCE = 'POST /api/admin/rounds/1/advance'

  async function openPreview(
    fields: Partial<NonNullable<AdvancePreview['supply']>>,
    respond: () => FakeResponse = () => ({ status: 200, body: inFirstRound('FILLING') }),
    get = started,
    topicsToWithdraw = 0,
  ) {
    const preview: AdvancePreview = {
      currentStage: { roundNo: null, stage: 'TOPIC_REVIEW' },
      nextStage: { roundNo: 1, stage: 'FILLING' },
      topicsToWithdraw,
      applicationsToReturn: 0,
      admissionsToCancel: 0,
      supply: {
        freePlaces: 4,
        unmatched: 4,
        majors: [{ majorId: 1, majorName: '网络', freePlaces: 1, unmatched: 1 }],
        ...fields,
      },
    }
    const { page, writes } = await openBatch(get, {
      'GET /api/admin/rounds/1/advance-preview': () => ({ status: 200, body: preview }),
      [ADVANCE]: respond,
    })
    await click(button(page, '推进到下一阶段'))
    return { page, writes, dialog: page.get('[role="dialog"]') }
  }

  async function confirmAdvance(page: Page) {
    await page.get('[role="dialog"] form').trigger('submit')
    await flushPromises()
  }

  it('显示将撤下的题目数和供需，确认后推进，页面显示新的阶段', async () => {
    const { page, writes, dialog } = await openPreview({}, undefined, undefined, 2)
    expect(dialog.text()).toContain('推进到第 1 轮填报')
    expect(dialog.text()).toContain('出题与审核期原定 2027-01-01 09:00（北京时间）结束')
    expect(dialog.text()).toContain('2 道没有通过审核的题目会被撤下')
    expect(dialog.text()).toMatch(/可录名额\s*4\s*未匹配人数\s*4/)
    expect(dialog.find('textarea').exists()).toBe(false)

    await confirmAdvance(page)

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      currentStage: { roundNo: null, stage: 'TOPIC_REVIEW' },
      confirmationReason: null,
    })
    expect(page.text()).toContain('当前阶段：第 1 轮填报')
    expect(page.text()).not.toContain('确认推进')
  })

  it('某专业名额不足时标出该专业，填写原因后推进（AC-34 ②）', async () => {
    const { page, writes, dialog } = await openPreview({
      majors: [{ majorId: 1, majorName: '网络', freePlaces: 0, unmatched: 1 }],
    })
    expect(dialog.get('tbody tr').text()).toContain('不足')

    await dialog.get('textarea').setValue('人工兜底')
    await confirmAdvance(page)

    expect(JSON.parse(writes()[0]!.body!).confirmationReason).toBe('人工兜底')
  })

  it('原因只有空格而被拒绝时，在原因旁说明', async () => {
    const reason = '须填写原因'
    const { page, dialog } = await openPreview(
      { majors: [{ majorId: 1, majorName: '网络', freePlaces: 0, unmatched: 1 }] },
      () =>
        problem(400, 'VALIDATION_FAILED', { errors: [{ field: 'confirmationReason', reason }] }),
    )

    await dialog.get('textarea').setValue('  ')
    await confirmAdvance(page)

    await vi.waitFor(() => expect(dialog.text()).toContain(reason))
  })

  it('总量不足时不能推进，并说明原因', async () => {
    const { page, dialog } = await openPreview({ freePlaces: 3 })

    expect(dialog.text()).toContain('名额不足，不能推进')
    expect(button(page, '确认推进').element.disabled).toBe(true)
  })

  it('他人已经推进时提示原因，关闭预览并重新加载批次', async () => {
    let batch = started()
    const detail = '批次的阶段已有变化，请刷新后重试'
    const { page } = await openPreview(
      {},
      () => problem(409, 'INVALID_STATE_TRANSITION', { title: '当前状态不允许此操作', detail }),
      () => batch,
    )

    batch = inFirstRound('FILLING')
    await confirmAdvance(page)

    expect(page.get('[role="alert"]').text()).toContain(detail)
    expect(page.text()).toContain('当前阶段：第 1 轮填报')
    expect(page.text()).not.toContain('确认推进')
  })
})

describe('推进到之后的阶段', () => {
  type Preview = Partial<AdvancePreview> & Pick<AdvancePreview, 'nextStage'>

  /** From the present stage of the batch */
  async function openPreview(batch: BatchDetails, preview: Preview, round = 1) {
    const { page, writes } = await openBatch(() => batch, {
      [`GET /api/admin/rounds/${round}/advance-preview`]: () => ({
        status: 200,
        body: {
          currentStage: batch.currentStage,
          topicsToWithdraw: 0,
          applicationsToReturn: 0,
          admissionsToCancel: 0,
          supply: null,
          ...preview,
        },
      }),
      [`POST /api/admin/rounds/${round}/advance`]: () => ({ status: 200, body: batch }),
    })
    await click(button(page, '推进到下一阶段'))
    return { page, writes, dialog: page.get('[role="dialog"]') }
  }

  it.each([
    [
      'FILLING',
      { nextStage: { roundNo: 1, stage: 'PROCESSING_1' } },
      '教师开始处理每名学生的第一志愿',
    ],
    [
      'PROCESSING_1',
      { nextStage: { roundNo: 1, stage: 'CONFIRMING' }, applicationsToReturn: 3 },
      '3 份教师没有处理的申请会被退回',
    ],
    [
      'CONFIRMING',
      { nextStage: { roundNo: 1, stage: 'CLOSED' }, admissionsToCancel: 2 },
      '2 名学生没有确认的录取会被取消',
    ],
  ] as const)('从 %s 推进时说明后果和影响的条数（AC-56 ②）', async (stage, preview, text) => {
    const { page, writes, dialog } = await openPreview(inFirstRound(stage), preview)
    expect(dialog.text()).toContain(text)
    expect(dialog.find('table').exists()).toBe(false)

    await dialog.get('form').trigger('submit')
    await flushPromises()

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      currentStage: { roundNo: 1, stage },
      confirmationReason: null,
    })
    expect(page.text()).not.toContain('确认推进')
  })

  it('推进到后续轮次时，总量不足也可以填写原因后继续（AC-54 ③）', async () => {
    const batch = inFirstRound('CLOSED')
    batch.rounds[0]!.status = 'CLOSED'
    batch.rounds.splice(1, 0, { ...draft().rounds[0]!, id: 5, roundNo: 2 })
    const { dialog, writes } = await openPreview(
      batch,
      {
        nextStage: { roundNo: 2, stage: 'FILLING' },
        supply: { freePlaces: 1, unmatched: 2, majors: [] },
      },
      5,
    )
    expect(dialog.text()).toMatch(/可录名额\s*1\s*未匹配人数\s*2\s*不足\s*1/)
    expect(button(dialog, '确认推进').element.disabled).toBe(false)

    await dialog.get('textarea').setValue('由调剂处理')
    await dialog.get('form').trigger('submit')
    await flushPromises()

    expect(JSON.parse(writes()[0]!.body!).confirmationReason).toBe('由调剂处理')
  })

  it('最后一个双选轮关闭后推进到调剂志愿填报', async () => {
    const batch = inFirstRound('CLOSED')
    batch.rounds[0]!.status = 'CLOSED'
    const nextStage = { roundNo: 2, stage: 'PREF_FILLING' } as const
    const { page, writes, dialog } = await openPreview(batch, { nextStage }, 2)
    expect(page.text()).toContain('当前阶段：第 1 轮关闭')
    expect(page.text()).toContain('当前阶段没有截止时间')
    expect(dialog.text()).toContain('未匹配的学生可以从还有余量的题目中填报调剂志愿，名额只能调增')

    await dialog.get('form').trigger('submit')
    await flushPromises()

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      currentStage: { roundNo: 1, stage: 'CLOSED' },
      confirmationReason: null,
    })
  })

  it('调剂志愿填报期间可以延长，也可以推进到填报结束', async () => {
    const nextStage = { roundNo: 2, stage: 'PREF_CLOSED' } as const
    const { page, writes, dialog } = await openPreview(
      inAllocationRound('PREF_FILLING'),
      { nextStage },
      2,
    )
    expect(button(page, '延长当前阶段').element.disabled).toBe(false)
    expect(dialog.text()).toContain('学生不能再提交、撤回调剂志愿或调整顺序')

    await dialog.get('form').trigger('submit')
    await flushPromises()

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      currentStage: { roundNo: 2, stage: 'PREF_FILLING' },
      confirmationReason: null,
    })
  })

  it.each([
    ['PREF_CLOSED', '在调剂页面冻结、查看方案并提交', 'allocation'],
    ['FROZEN', '在调剂页面冻结、查看方案并提交', 'allocation'],
    ['COMMITTED', '在人工兜底页面处理剩余的学生', 'fallback'],
    ['SKIPPED', '在人工兜底页面处理剩余的学生', 'fallback'],
  ] as const)('调剂轮为 %s 时不能在这里推进，链接到之后的页面', async (stage, text, path) => {
    const { page } = await openBatch(() => inAllocationRound(stage))

    expect(page.text()).not.toContain('推进到下一阶段')
    expect(page.text()).not.toContain('延长当前阶段')
    const link = page.findAll('main p a').find((other) => other.text().endsWith(text))
    expect(link?.attributes('href')).toBe(`/admin/batches/7/${path}`)
  })
})

describe('延长当前阶段', () => {
  const EXTEND = 'POST /api/admin/batches/7/extend-stage'

  async function openDialog(respond: () => FakeResponse) {
    vi.setSystemTime('2027-01-05T00:00:00Z')
    const { page, writes } = await openBatch(() => inFirstRound('FILLING'), { [EXTEND]: respond })
    expect(page.text()).toContain('已于 2027-01-04 09:00（北京时间）截止，等待管理员推进')
    await click(button(page, '延长当前阶段'))
    const dialog = page.get('[role="dialog"]')
    // The present time is filled in and would change nothing
    expect(button(dialog, '提交').element.disabled).toBe(true)
    await field(dialog, '新的截止时间（北京时间）').setValue('2027-01-06T09:00')
    await field(dialog, '原因').setValue('系统故障')
    await dialog.get('form').trigger('submit')
    await flushPromises()
    return { page, writes, dialog }
  }

  it('截止时间已过时可以延长，按北京时间填写并说明原因，页面显示新的时间窗（AC-55 ③）', async () => {
    const extended = inFirstRound('FILLING')
    extended.stages[1]!.endAt = '2027-01-06T01:00:00Z'
    const { page, writes } = await openDialog(() => ({ status: 200, body: extended }))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({
      stage: { roundNo: 1, stage: 'FILLING' },
      endAt: '2027-01-06T01:00:00Z',
      reason: '系统故障',
    })
    expect(page.text()).toMatch(/当前阶段：第 1 轮填报\s*2027-01-06 09:00（北京时间）截止/)
    expect(page.find('[role="dialog"]').exists()).toBe(false)
  })

  it('被服务器拒绝时，原因显示在时间旁，输入保留', async () => {
    const reason = '须晚于原来的截止时间和现在的时间'
    const { dialog } = await openDialog(() =>
      problem(400, 'VALIDATION_FAILED', { errors: [{ field: 'endAt', reason }] }),
    )

    await vi.waitFor(() => expect(dialog.text()).toContain(reason))
    expect(field(dialog, '原因').element.value).toBe('系统故障')
  })
})

describe('已冻结的内容不可修改，并说明原因', () => {
  /** For each stage how many of its two times can be changed */
  const changeable = (page: Page) =>
    page.findAll('table tbody tr').map((row) => row.findAll('input:enabled').length)

  it('出题与审核期开始后：只有它的时间窗', async () => {
    const { page } = await openBatch(started)

    expect(changeable(page)).toEqual([0, 2, 2, 2, 2])
    expect(rowTexts(page)[0]).toEqual(['出题与审核期', '2026-12-25 09:00', '2027-01-01 09:00'])
    expect(page.text()).toContain('阶段开始后不能再修改它的时间窗')
    expect(radio(page, 0, 1).element.disabled).toBe(false)
    expect(radio(page, 1, 1).element.disabled).toBe(false)
  })

  it('第一轮进行中：双选轮数、本轮的设置和已开始的阶段', async () => {
    const { page } = await openBatch(() => inFirstRound('PROCESSING_1'))

    expect(page.text()).toMatch(/第 1 轮第 1 处理分段\s*2027-01-06 09:00（北京时间）截止/)
    expect(changeable(page)).toEqual([0, 0, 0, 2, 2])
    expect(radio(page, 0, 1).element.disabled).toBe(true)
    expect(page.text()).toContain('第一轮填报已经开始，不能再修改双选轮数')
    expect(radio(page, 1, 1).element.disabled).toBe(true)
    expect(page.findAll('fieldset')[0]!.text()).toContain('本轮填报已经开始，不能再修改')
    expect(radio(page, 2, 1).element.disabled).toBe(false)
    expect(limits(page).map(({ element }) => element.disabled)).toEqual([true, false])
  })

  it('批次已结束：全部', async () => {
    const { page } = await openBatch(() => ({ ...draft(), status: 'CLOSED' }))

    const inputs = page.findAll<HTMLInputElement>('main input')
    expect(inputs.every(({ element }) => element.disabled)).toBe(true)
    expect(changeable(page)).toEqual([0, 0, 0, 0, 0])
    expect(page.text()).toContain('批次已结束，不能再修改')
    expect(page.find('main button').exists()).toBe(false)
  })
})
