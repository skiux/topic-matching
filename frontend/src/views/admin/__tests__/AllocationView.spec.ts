import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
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
import type {
  AllocationDetail,
  AllocationExport,
  AllocationOverview,
  AllocationRun,
  AllocationVerification,
} from '@/api/allocations'
import type { StageRef } from '@/api/batches'
import { inAllocationRound, inFirstRound } from './batchData'
import { recordDownloads, textOf } from './importData'

type Page = DOMWrapper<Element>

const FREEZE = 'POST /api/admin/rounds/2/allocation/freeze'
const COMMIT = 'POST /api/admin/rounds/2/allocation/commit'
const VOID = 'POST /api/admin/allocation-runs/31/void'

/** The plan of the given freeze, frozen at 09:00 in Shanghai */
const planned = (runNo: number): AllocationRun => ({
  id: 30 + runNo,
  roundId: 2,
  runNo,
  status: 'PLANNED',
  algorithmVersion: 'ALLOC-RSD-1',
  seed: 281474976710655,
  inputSha256: 'a1'.repeat(32),
  snapshotSha256: 'b2'.repeat(32),
  poolSize: 3,
  preferenceCount: 1,
  randomCount: 1,
  unassignedCount: 1,
  triggeredBy: 'admin',
  startedAt: `2027-01-1${runNo}T01:00:00Z`,
  finishedAt: `2027-01-1${runNo}T01:00:01Z`,
  committedBy: null,
  committedAt: null,
  voidedBy: null,
  voidedAt: null,
  voidReason: null,
})

const committed = (): AllocationRun => ({
  ...planned(1),
  status: 'COMMITTED',
  committedBy: 'admin2',
  committedAt: '2027-01-11T02:00:00Z',
})

/** @param voidedBy null for the system */
const voided = (voidedBy: string | null, voidReason: string): AllocationRun => ({
  ...planned(1),
  status: 'VOIDED',
  voidedBy,
  voidedAt: '2027-01-11T02:00:00Z',
  voidReason,
})

const detail = (sequenceNo: number, fields: Partial<AllocationDetail>): AllocationDetail => ({
  sequenceNo,
  studentId: sequenceNo,
  studentNo: `202300${sequenceNo}`,
  studentName: `学生${sequenceNo}`,
  majorName: '软件工程',
  matchType: 'UNASSIGNED',
  topicTitle: null,
  teacherName: null,
  preferenceRank: null,
  candidateCount: null,
  drawnIndex: null,
  preferenceMisses: [],
  changed: false,
  ...fields,
})

const DETAILS = [
  detail(1, {
    matchType: 'ALLOCATION_PREFERENCE',
    topicTitle: '选题系统',
    teacherName: '李老师',
    preferenceRank: 2,
    preferenceMisses: [{ preferenceRank: 1, reason: 'TOPIC_FULL' }],
  }),
  detail(2, {
    matchType: 'ALLOCATION_RANDOM',
    topicTitle: '图像识别',
    teacherName: '王老师',
    candidateCount: 5,
    drawnIndex: 2,
    preferenceMisses: [{ preferenceRank: 1, reason: 'MAJOR_QUOTA_FULL' }],
  }),
  detail(3, { candidateCount: 0 }),
]

/** What the fake server has; the handlers of a test can change it */
interface Server {
  stage: StageRef['stage']
  runs?: AllocationRun[]
  supply?: AllocationOverview['supply']
  details?: AllocationDetail[]
  verification?: AllocationVerification
}

async function openAllocation(
  server: Server,
  handlers: Record<string, () => FakeResponse | Promise<FakeResponse>> = {},
) {
  const enough = { freePlaces: 3, unmatched: 3, majors: [] }
  const overview = (): AllocationOverview => ({
    studentsWithPreferences: 2,
    supply: server.supply ?? enough,
    runs: server.runs ?? [],
  })
  const details = () => ({ status: 200, body: { items: server.details ?? DETAILS, total: 45 } })
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: inAllocationRound(server.stage) }),
    'GET /api/admin/rounds/2/allocation': () => ({ status: 200, body: overview() }),
    'GET /api/admin/allocation-runs/31/details': details,
    'GET /api/admin/allocation-runs/32/details': details,
    'GET /api/admin/allocation-runs/31/verification': () => ({
      status: 200,
      body: server.verification,
    }),
    ...handlers,
  })
  const page = await openApp('/admin/batches/7/allocation')
  return {
    page,
    /** The queries for the details, without their common path */
    lists: () =>
      requests
        .map(({ url }) => /allocation-runs\/(\d+\/details\?.*)/.exec(url)?.[1])
        .filter((url) => url),
    writes: () => requests.filter(({ method }) => method !== 'GET'),
  }
}

const main = (page: Page) => page.get('main').text()
const message = (page: Page) => page.get('.el-message').text()
/** The status of the run that is shown */
const tag = (page: Page) => page.get('main .history .el-tag')
const dialogOf = (page: Page) => page.get('[role="dialog"]')
/** The names and values of the figures, for example 已占用 2 */
const figures = (page: Page) =>
  page.findAll('main dl > div').map((figure) =>
    figure
      .findAll('dt, dd')
      .map((part) => part.text())
      .join(' '),
  )
/** The texts of the cells of the last table, which is that of the plan */
const plan = (page: Page) =>
  page
    .findAll('.el-table')
    .at(-1)!
    .findAll('tbody tr')
    .map((row) => row.findAll('td').map((cell) => cell.text()))

describe('冻结之前', () => {
  it.each([
    ['调剂轮没有开始', inFirstRound('CLOSED'), '在批次设置页面推进到调剂志愿填报'],
    [
      '正在填报调剂志愿（AC-16）',
      inAllocationRound('PREF_FILLING'),
      /填报阶段结束后，可以在这里冻结.*未匹配的学生\s*3\s*已提交调剂志愿\s*2\s*没有提交\s*1.*视为服从随机分配/,
    ],
    ['调剂已跳过（AC-65）', inAllocationRound('SKIPPED'), '没有未匹配的学生，调剂已跳过'],
  ])('%s时说明情况，不能冻结', async (_, batch, text) => {
    const { page } = await openAllocation(
      { stage: 'PREF_FILLING' },
      { 'GET /api/admin/batches/7': () => ({ status: 200, body: batch }) },
    )

    expect(main(page)).toMatch(text)
    expect(page.find('main button').exists()).toBe(false)
  })

  it('名额足够时确认后冻结，不需要原因，之后显示方案', async () => {
    const server: Server = { stage: 'PREF_CLOSED' }
    const { page, writes } = await openAllocation(server, {
      [FREEZE]: () => {
        Object.assign(server, { stage: 'FROZEN', runs: [planned(1)] })
        return { status: 200, body: planned(1) }
      },
    })
    expect(main(page)).toMatch(/可录名额\s*3\s*未匹配人数\s*3/)

    await click(button(page, '冻结并生成方案'))
    expect(dialogOf(page).text()).toContain('种子在第一次冻结时生成，之后不变')
    expect(dialogOf(page).find('textarea').exists()).toBe(false)
    await click(button(page, '确认冻结'))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({ confirmationReason: null })
    expect(page.find('[role="dialog"]').exists()).toBe(false)
    expect(main(page)).toContain('名额、题目、录取和参与名单都不能修改')
    expect(main(page)).toContain('第 1 次冻结的方案')
  })

  const network = { majorId: 1, majorName: '网络工程', freePlaces: 0, unmatched: 1 }
  const shortages: [string, AllocationOverview['supply']][] = [
    ['总量', { freePlaces: 2, unmatched: 3, majors: [] }],
    ['某个专业的名额', { freePlaces: 3, unmatched: 3, majors: [network] }],
  ]
  it.each(shortages)('%s不足时，须填写原因才能冻结（AC-54 ③）', async (_, supply) => {
    const { page, writes } = await openAllocation(
      { stage: 'PREF_CLOSED', supply },
      { [FREEZE]: () => ({ status: 200, body: planned(1) }) },
    )

    await click(button(page, '冻结并生成方案'))
    await click(button(page, '确认冻结'))
    expect(writes()).toHaveLength(0)
    await field(dialogOf(page), '名额不足，仍要冻结的原因').setValue('由人工兜底')
    await click(button(page, '确认冻结'))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({ confirmationReason: '由人工兜底' })
  })

  it('其他管理员已经冻结时（409），提示原因，关闭对话框并显示现有的方案', async () => {
    const text = '调剂已由其他管理员冻结，请刷新后查看方案'
    const server: Server = { stage: 'PREF_CLOSED' }
    const { page } = await openAllocation(server, {
      [FREEZE]: () => {
        Object.assign(server, { stage: 'FROZEN', runs: [planned(1)] })
        return problem(409, 'INVALID_STATE_TRANSITION', { detail: text })
      },
    })

    await click(button(page, '冻结并生成方案'))
    await click(button(page, '确认冻结'))

    expect(message(page)).toBe(text)
    expect(page.find('[role="dialog"]').exists()).toBe(false)
    expect(main(page)).toContain('第 1 次冻结的方案')
  })
})

describe('方案', () => {
  afterEach(() => vi.restoreAllMocks())

  it('显示统计、冻结的人和时间、种子、算法版本和摘要', async () => {
    const { page } = await openAllocation({ stage: 'FROZEN', runs: [planned(1)] })

    expect(figures(page)).toEqual(['调剂池 3', '志愿命中 1', '随机分配 1', '未分配 1'])
    expect(tag(page).text()).toBe('待提交')
    expect(tag(page).attributes('title')).toBe('PLANNED')
    expect(main(page)).toContain('冻结：admin，2027-01-11 09:00（北京时间）')
    const items = page.findAll('.el-descriptions__content').map((item) => item.text())
    expect(items).toEqual([
      '281474976710655',
      'ALLOC-RSD-1',
      planned(1).inputSha256,
      planned(1).snapshotSha256,
    ])
  })

  it('按处理顺序说明每名学生的结果和依据（AC-17、AC-18、AC-19）', async () => {
    const { page } = await openAllocation({ stage: 'FROZEN', runs: [planned(1)] })

    const [preference, random, unassigned] = plan(page)
    expect(preference).toEqual([
      '1',
      '2023001',
      '学生1',
      '软件工程',
      expect.stringMatching(/^志愿命中\s*第 2 志愿$/),
      '选题系统',
      '李老师',
      '第 1 志愿：题目已录满',
    ])
    expect(random!.slice(4, 7)).toEqual(['随机分配', '图像识别', '王老师'])
    expect(random![7]).toMatch(/^第 1 志愿：本专业配额已满\s*从 5 道可选题目中抽中第 3 道$/)
    expect(unassigned!.slice(4)).toEqual(['未分配', '—', '—', '轮到该生时没有可分配的题目'])
  })

  it('按结果和学号、姓名或题目筛选，在服务端分页', async () => {
    const { page, lists } = await openAllocation({ stage: 'FROZEN', runs: [planned(1)] })

    await choose(page, '结果', '随机分配')
    await field(page, '学号、姓名或题目包含').setValue(' 图像 ')
    await click(button(page, '查询'))
    await click(page.get('.el-pagination .btn-next'))

    const filter = `matchType=ALLOCATION_RANDOM&keyword=${encodeURIComponent('图像')}`
    expect(lists()).toEqual([
      '31/details?page=1&size=20',
      `31/details?${filter}&page=1&size=20`,
      `31/details?${filter}&page=2&size=20`,
    ])
  })

  it('复核一致时，提交后的人工修改另外说明，不算不一致（AC-20）', async () => {
    const { page } = await openAllocation({
      stage: 'COMMITTED',
      runs: [committed()],
      details: [detail(1, { changed: true }), detail(2, {})],
      verification: { problem: null, changed: 1 },
    })
    expect(plan(page).map((row) => row[4])).toEqual([
      expect.stringMatching(/^未分配\s*已被人工修改$/),
      '未分配',
    ])
    const link = page.findAll('main a').find((other) => other.text() === '已被人工修改')
    expect(link?.attributes('href')).toBe('/admin/batches/7/logs?studentNo=2023001')

    await click(button(page, '复核'))

    expect(page.get('[role="status"]').text()).toMatch(
      /^用保存的快照重算，结果与明细逐条一致。\s*提交后有 1 名学生的结果被人工修改。$/,
    )
  })

  it('复核不一致时显示第一处不符（AC-20）', async () => {
    const { page } = await openAllocation({
      stage: 'COMMITTED',
      runs: [committed()],
      verification: { problem: '第 2 条明细与重算的结果不同', changed: 0 },
    })

    await click(button(page, '复核'))

    expect(page.get('[role="status"]').text()).toBe('复核发现不一致：第 2 条明细与重算的结果不同')
  })

  it('下载供离线复核的运行记录', async () => {
    const downloads = recordDownloads()
    const exported: AllocationExport = {
      runId: 31,
      algorithmVersion: 'ALLOC-RSD-1',
      seed: 281474976710655,
      inputSha256: planned(1).inputSha256,
      snapshotSha256: planned(1).snapshotSha256,
      snapshot: '{"algorithm_version":"ALLOC-RSD-1","input":{},"seed":281474976710655}',
      details: [{ sequenceNo: 1, studentId: 9, matchType: 'UNASSIGNED', candidateCount: 0 }],
    }
    const { page } = await openAllocation(
      { stage: 'FROZEN', runs: [planned(1)] },
      { 'GET /api/admin/allocation-runs/31/export': () => ({ status: 200, body: exported }) },
    )

    await click(button(page, '下载运行记录'))

    expect(downloads.map(({ name }) => name)).toEqual(['allocation-run-31.json'])
    expect(JSON.parse(await textOf(downloads[0]!.blob))).toEqual(exported)
  })
})

describe('提交和作废', () => {
  it('确认后提交方案，请求返回前按钮不可用，之后不能再提交或作废', async () => {
    let respond = (_response: FakeResponse) => {}
    const server: Server = { stage: 'FROZEN', runs: [planned(1)] }
    const { page, writes } = await openAllocation(server, {
      [COMMIT]: () => new Promise<FakeResponse>((resolve) => (respond = resolve)),
    })

    await click(button(page, '提交方案'))
    expect(page.get('.el-message-box').text()).toContain(
      '提交后录取立即生效，不需要学生或教师确认，也不能撤销，之后只能人工调整。未分到题目的 1 名学生转为人工兜底。',
    )
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))
    expect(button(page, '提交方案').element.disabled).toBe(true)
    expect(button(page, '作废方案').element.disabled).toBe(true)
    Object.assign(server, { stage: 'COMMITTED', runs: [committed()] })
    respond({ status: 200, body: committed() })
    await flushPromises()

    expect(writes()).toHaveLength(1)
    // The plan on the page, so that the server can refuse if it is not the present one any more
    expect(JSON.parse(writes()[0]!.body!)).toEqual({ runId: planned(1).id })
    expect(main(page)).toContain('方案已提交，录取已经生效')
    expect(main(page)).toContain('提交：admin2，2027-01-11 10:00（北京时间）')
    expect(main(page)).not.toContain('提交方案')
    expect(main(page)).not.toContain('作废方案')
  })

  it('数据与快照不一致时（409），说明系统已作废方案，重新加载后可以再次冻结（AC-67）', async () => {
    const text = '数据与冻结时不一致，方案已作废，请重新冻结'
    const server: Server = { stage: 'FROZEN', runs: [planned(1)] }
    const { page } = await openAllocation(server, {
      [COMMIT]: () => {
        const run = voided(null, 'ALLOCATION_SNAPSHOT_MISMATCH')
        Object.assign(server, { stage: 'PREF_CLOSED', runs: [run] })
        return problem(409, 'ALLOCATION_SNAPSHOT_MISMATCH', { detail: text })
      },
    })

    await click(button(page, '提交方案'))
    await click(button(page, '确定'))

    expect(message(page)).toBe(text)
    expect(main(page)).toMatch(
      /作废：系统，2027-01-11 10:00（北京时间）\s*原因：提交时数据与快照不一致/,
    )
    expect(main(page)).toContain('冻结并生成方案')
    expect(main(page)).not.toContain('提交方案')
  })

  it('其他管理员已经提交时（409），提示原因并显示提交后的情况（AC-21）', async () => {
    const text = '调剂结果已经提交'
    const server: Server = { stage: 'FROZEN', runs: [planned(1)] }
    const { page } = await openAllocation(server, {
      [COMMIT]: () => {
        Object.assign(server, { stage: 'COMMITTED', runs: [committed()] })
        return problem(409, 'ALLOCATION_ALREADY_EXECUTED', { title: text, detail: text })
      },
    })

    await click(button(page, '提交方案'))
    await click(button(page, '确定'))

    expect(message(page)).toBe(text)
    expect(tag(page).text()).toBe('已提交')
    expect(tag(page).attributes('title')).toBe('COMMITTED')
    expect(main(page)).not.toContain('提交方案')
  })

  it('填写原因后作废，重新冻结后列出两次运行，可以查看任一次的方案（AC-68）', async () => {
    const server: Server = { stage: 'FROZEN', runs: [planned(1)] }
    const { page, lists, writes } = await openAllocation(server, {
      [VOID]: () => {
        Object.assign(server, { stage: 'PREF_CLOSED', runs: [voided('admin', '容量有误')] })
        return { status: 200, body: server.runs![0] }
      },
      [FREEZE]: () => {
        Object.assign(server, { stage: 'FROZEN', runs: [planned(2), ...server.runs!] })
        return { status: 200, body: planned(2) }
      },
    })

    await click(button(page, '作废方案'))
    await click(button(dialogOf(page), '确认作废'))
    expect(writes()).toHaveLength(0)
    await field(dialogOf(page), '原因').setValue('容量有误')
    await click(button(dialogOf(page), '确认作废'))
    expect(JSON.parse(writes()[0]!.body!)).toEqual({ reason: '容量有误' })
    expect(main(page)).toMatch(/作废：admin，2027-01-11 10:00（北京时间）\s*原因：容量有误/)

    await click(button(page, '冻结并生成方案'))
    await click(button(page, '确认冻结'))
    const runs = page.findAll('.el-table').at(-1)!.findAll('tbody tr')
    expect(runs.map((row) => row.text())).toEqual([
      expect.stringMatching(/^第 2 次\s*待提交.*正在查看$/s),
      expect.stringMatching(/^第 1 次\s*已作废.*原因：容量有误\s*查看方案$/s),
    ])
    expect(button(page, '提交方案').element.disabled).toBe(false)

    vi.stubGlobal('scrollTo', vi.fn())
    await click(button(runs[1]!, '查看方案'))
    expect(window.scrollTo).toHaveBeenCalledWith(0, 0)
    expect(main(page)).toContain('第 1 次冻结的方案')
    expect(main(page)).not.toContain('提交方案')
    expect(lists().at(-1)).toBe('31/details?page=1&size=20')
  })
})
