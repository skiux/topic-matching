import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import {
  button,
  choose,
  click,
  fakeServer,
  openApp,
  problem,
  type FakeResponse,
} from '@/__tests__/testApp'
import type { BatchDetails } from '@/api/batches'
import type { ParticipantPage } from '@/api/participants'
import type { Publication } from '@/api/publications'
import { inFirstRound } from './batchData'
import { recordDownloads } from './importData'

type Page = DOMWrapper<Element>

/** The first round is settled, the second one is not yet; the allocation follows */
function inSecondRound(): BatchDetails {
  const batch = inFirstRound('CONFIRMING')
  const [first, allocation] = batch.rounds
  return {
    ...batch,
    currentStage: { roundNo: 2, stage: 'CONFIRMING' },
    rounds: [
      { ...first!, status: 'CLOSED', stage: 'CLOSED' },
      { ...first!, id: 3, roundNo: 2 },
      { ...allocation!, roundNo: 3 },
    ],
  }
}

/** The allocation has been committed */
function afterAllocation(): BatchDetails {
  const batch = inSecondRound()
  return {
    ...batch,
    currentStage: { roundNo: 3, stage: 'COMMITTED' },
    rounds: batch.rounds.map((round) => ({
      ...round,
      status: 'CLOSED',
      stage: round.type === 'ALLOCATION' ? 'COMMITTED' : 'CLOSED',
    })),
  }
}

/** A version of the results of the first round */
const version = (versionNo: number): Publication => ({
  publication: {
    id: versionNo,
    roundNo: 1,
    versionNo,
    publishedAt: `2027-03-1${versionNo}T01:00:00Z`,
  },
  allocationRuns: null,
  admissions: [
    {
      studentNo: `202300${versionNo}`,
      studentName: '张三',
      majorName: '软件工程',
      className: '软工 1 班',
      topicTitle: '选题系统',
      teacherName: '李老师',
      source: 'DUAL_SELECTION',
      roundNo: 1,
    },
  ],
})

/** A version of the results of the batch */
const finalVersion = (versionNo: number): Publication => ({
  publication: {
    id: 2 + versionNo,
    roundNo: null,
    versionNo,
    publishedAt: `2027-05-1${versionNo}T01:00:00Z`,
  },
  allocationRuns: 2,
  admissions: [{ ...version(1).admissions[0]!, source: 'ALLOCATION', roundNo: null }],
})

/** Only the number of the students counts here */
const participants = (total: number): ParticipantPage => ({ items: [], total })

const VERSION_1 = '第 1 轮双选结果，第 1 版，2027-03-11 09:00'
const VERSION_2 = '第 1 轮双选结果，第 2 版，2027-03-12 09:00'
const FINAL_1 = '最终结果，第 1 版，2027-05-11 09:00'
const FINAL_2 = '最终结果，第 2 版，2027-05-12 09:00'
const PUBLISH = '发布第 1 轮公示'
const PUBLISH_FINAL = '发布最终公示'
/** Once the results have been published */
const PUBLISH_AGAIN = '发布新版本'
const EXPORT = '导出结果'
const CLOSE = '结束批次'

type Handler = () => FakeResponse | Promise<FakeResponse>

/**
 * @param publications the latest first, like those of the server
 * @param respond the answer to the request to publish the first round
 * @param handlers for the final results
 */
async function openPublications(
  publications: Publication[],
  respond: () => FakeResponse = () => problem(500, 'INTERNAL_ERROR'),
  batch = inSecondRound,
  handlers: Record<string, Handler> = {},
) {
  const content = (id: number) => () => ({
    status: 200,
    body: publications.find(({ publication }) => publication.id === id),
  })
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: batch() }),
    'GET /api/publications': () => ({
      status: 200,
      body: publications.map(({ publication }) => publication),
    }),
    'GET /api/publications/1': content(1),
    'GET /api/publications/2': content(2),
    'GET /api/publications/3': content(3),
    'GET /api/publications/4': content(4),
    'GET /api/admin/batches/7/participants': () => ({ status: 200, body: participants(0) }),
    'POST /api/admin/rounds/1/publications': respond,
    ...handlers,
  })
  const page = await openApp('/admin/batches/7/publications')
  return {
    page,
    urls: () => requests.map(({ url }) => url),
    writes: () => requests.filter(({ method }) => method !== 'GET'),
  }
}

/** Presses a button and confirms */
async function confirm(page: Page, text: string, part = page) {
  await click(button(part, text))
  await click(button(page, '确定'))
  // Otherwise the next confirmation would find the buttons of this one
  await vi.waitFor(() => expect(page.find('.el-message-box').exists()).toBe(false))
}

const publish = (page: Page) => confirm(page, PUBLISH)

const main = (page: Page) => page.get('main').text()
const chosen = (page: Page) => page.get('.el-select').text()
/** The texts of the cells of a table */
const cellsOf = (table: Pick<Page, 'findAll'>) =>
  table.findAll('tbody td').map((cell) => cell.text())
/** What has been published and what can be done, a row for each kind of results */
const overview = (page: Page) =>
  page
    .get('main .el-table')
    .findAll('tbody tr')
    .map((row) => row.findAll('td').map((cell) => cell.text()))
const message = (page: Page) => page.get('.el-message').text()
/** The buttons that can be used */
const enabled = (page: Page) =>
  page.findAll('main button:not(:disabled)').map((found) => found.text())

describe('管理员发布公示', () => {
  it('双选轮结算后才能发布，之前说明原因；调剂轮没有发布按钮（AC-63 ①）', async () => {
    const { page } = await openPublications([])

    expect(overview(page).slice(0, 2)).toEqual([
      ['第 1 轮双选', '待发布', '—', '—', PUBLISH],
      ['第 2 轮双选', '未发布', '—', '—', '结算后可以发布'],
    ])
    expect(overview(page)).toHaveLength(3)
    expect(main(page)).toContain('暂无公示')
    expect(enabled(page)).toEqual([PUBLISH])
  })

  it('确认后发布，并显示新的版本（AC-63 ②）', async () => {
    const publications = [version(1)]
    const { page, writes } = await openPublications(publications, () => {
      publications.unshift(version(2))
      return { status: 200, body: version(2) }
    })

    await click(button(page, PUBLISH_AGAIN))
    expect(page.get('.el-message-box').text()).toContain(
      '公示对本批次的全部学生和教师可见，发布后不能撤回，之后的修改只能发布新版本',
    )
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes()).toHaveLength(1)
    expect(chosen(page)).toBe(VERSION_2)
    expect(overview(page)[0]).toEqual([
      '第 1 轮双选',
      '已发布',
      '第 2 版',
      '2027-03-12 09:00',
      PUBLISH_AGAIN,
    ])
    expect(cellsOf(page.findAll('main .el-table')[1]!)).toEqual([
      '2023002',
      '张三',
      '软件工程',
      '软工 1 班',
      '选题系统',
      '李老师',
      '第 1 轮双选',
    ])
    expect(page.find('.el-message').exists()).toBe(false)
  })

  it('取消确认时不发布', async () => {
    const { page, writes } = await openPublications([])

    await click(button(page, PUBLISH))
    await click(button(page, '取消'))

    expect(writes()).toHaveLength(0)
  })

  it('结果没有变化时说明没有产生新版本，并显示现有的公示', async () => {
    const { page } = await openPublications([version(2), version(1)], () => ({
      status: 200,
      body: version(2),
    }))
    await choose(page, '公示', VERSION_1)

    await confirm(page, PUBLISH_AGAIN)

    expect(message(page)).toBe('第 1 轮公示的结果没有变化，没有产生新版本')
    expect(chosen(page)).toBe(VERSION_2)
  })

  it.each([
    ['STAGE_CLOSED', '本轮结算完成后才能发布公示'],
    ['INVALID_STATE_TRANSITION', '本轮结果没有变化，不需要再次发布'],
  ])('返回 409 %s 时显示服务器的说明，并重新加载公示（AC-63 ①）', async (code, detail) => {
    const publications: Publication[] = []
    const { page } = await openPublications(publications, () => {
      publications.unshift(version(1))
      return problem(409, code, { detail })
    })

    await publish(page)

    expect(message(page)).toContain(detail)
    expect(chosen(page)).toBe(VERSION_1)
  })

  it('批次已经结束时（409）重新加载批次，不能再发布，已有的公示仍可以查看', async () => {
    let batch = inSecondRound()
    const { page } = await openPublications(
      [version(1)],
      () => {
        batch = { ...batch, status: 'CLOSED', currentStage: null }
        return problem(409, 'STAGE_CLOSED')
      },
      () => batch,
    )

    await confirm(page, PUBLISH_AGAIN)

    expect(message(page)).toContain('当前阶段不允许此操作')
    expect(enabled(page)).not.toContain(PUBLISH_AGAIN)
    expect(main(page)).toContain('批次已结束，不能再发布')
    expect(chosen(page)).toBe(VERSION_1)
  })
})

describe('最终结果', () => {
  const PARTICIPANTS = 'GET /api/admin/batches/7/participants'
  const PUBLICATIONS = 'POST /api/admin/batches/7/publications'
  const CLOSING = 'POST /api/admin/batches/7/close'
  const FILE = 'GET /api/admin/batches/7/results/export'

  const openFinal = (
    publications: Publication[],
    handlers: Record<string, Handler> = {},
    batch = afterAllocation,
  ) => openPublications(publications, undefined, batch, handlers)

  const closedBatch = (): BatchDetails => ({
    ...afterAllocation(),
    status: 'CLOSED',
    currentStage: null,
  })

  it('调剂结束前不能发布、导出和结束，并说明原因（AC-72 ①、AC-73 ①）', async () => {
    const { page } = await openPublications([])

    expect(overview(page).at(-1)).toEqual([
      '最终结果',
      '未发布',
      '—',
      '—',
      '调剂结束后可以发布和导出',
    ])
    expect(main(page)).toContain('发布最终公示后可以结束批次')
    expect(enabled(page)).toEqual([PUBLISH])
  })

  it('还有学生待指派时不能发布和结束，说明人数并链接到人工兜底页面（AC-72 ①）', async () => {
    const { page, urls } = await openFinal([finalVersion(1)], {
      [PARTICIPANTS]: () => ({ status: 200, body: participants(2) }),
    })

    expect(urls()).toContain('/api/admin/batches/7/participants?matchStatus=MANUAL&page=1&size=1')
    expect(main(page)).toContain('还有 2 名学生待指派，在人工兜底页面处理后可以发布')
    expect(main(page)).toContain('处理待指派的学生并发布新的最终公示后可以结束批次')
    expect(page.get('main tbody a').attributes('href')).toBe('/admin/batches/7/fallback')
    expect(enabled(page)).toEqual([PUBLISH, '发布第 2 轮公示', EXPORT])
  })

  it('发布时又有学生待指派（409）：显示原因并重新加载（AC-72 ①）', async () => {
    const detail = '调剂结束、且每名参与学生都已有录取或已退出后，才能发布最终公示和结束批次'
    let remaining = 0
    const { page } = await openFinal([], {
      [PARTICIPANTS]: () => ({ status: 200, body: participants(remaining) }),
      [PUBLICATIONS]: () => {
        remaining = 1
        return problem(409, 'INVALID_STATE_TRANSITION', { detail })
      },
    })

    await confirm(page, PUBLISH_FINAL)

    expect(message(page)).toContain(detail)
    expect(main(page)).toContain('还有 1 名学生待指派')
  })

  it('确认后发布最终公示，之后可以结束批次；再次发布得到新的版本，旧的仍可以查看（AC-24、AC-72 ②）', async () => {
    const publications = [version(1)]
    const { page, writes } = await openFinal(publications, {
      [PUBLICATIONS]: () => {
        publications.unshift(finalVersion(publications.length))
        return { status: 200, body: publications[0] }
      },
    })
    expect(main(page)).toContain('发布最终公示后可以结束')
    expect(enabled(page)).not.toContain(CLOSE)

    await click(button(page, PUBLISH_FINAL))
    expect(page.get('.el-message-box').text()).toContain(
      '发布后不能撤回，之后的修改只能发布新版本。确定发布最终公示吗？',
    )
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes()).toHaveLength(1)
    expect(chosen(page)).toBe(FINAL_1)
    expect(enabled(page)).toContain(CLOSE)

    await vi.waitFor(() => expect(page.find('.el-message-box').exists()).toBe(false))
    // The first round has been published as well
    await confirm(
      page,
      PUBLISH_AGAIN,
      page.findAll('main .el-table')[0]!.findAll('tbody tr').at(-1),
    )
    expect(chosen(page)).toBe(FINAL_2)
    await choose(page, '公示', FINAL_1)
    expect(main(page)).toContain('已有更新的版本')
  })

  it('最终结果没有变化时说明没有产生新版本', async () => {
    const { page } = await openFinal([finalVersion(1)], {
      [PUBLICATIONS]: () => ({ status: 200, body: finalVersion(1) }),
    })

    await confirm(page, PUBLISH_AGAIN)

    expect(message(page)).toBe('最终公示的结果没有变化，没有产生新版本')
    expect(chosen(page)).toBe(FINAL_1)
  })

  it('确认后结束批次；结束后只能导出和查看公示（AC-72 ③）', async () => {
    const { page, writes } = await openFinal([finalVersion(1)], {
      [CLOSING]: () => ({ status: 200, body: closedBatch() }),
    })

    await click(button(page, CLOSE))
    expect(page.get('.el-message-box').text()).toContain(
      '结束后本批次不能再修改，公示、导出和流水仍可以查询。',
    )
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes()).toHaveLength(1)
    expect(main(page)).toContain('批次已结束')
    expect(enabled(page)).toEqual([EXPORT])
    expect(chosen(page)).toBe(FINAL_1)
  })

  it('最终公示之后录取有变化时不能结束（409）：显示原因并重新加载，发布新的版本后可以结束（AC-72 ④）', async () => {
    const detail = '最终公示之后录取有变化，请先发布新的最终公示'
    const publications = [finalVersion(1)]
    const { page, urls } = await openFinal(publications, {
      [CLOSING]: () =>
        publications.length === 1
          ? problem(409, 'INVALID_STATE_TRANSITION', { detail })
          : { status: 200, body: closedBatch() },
      [PUBLICATIONS]: () => {
        publications.unshift(finalVersion(2))
        return { status: 200, body: finalVersion(2) }
      },
    })

    await confirm(page, CLOSE)

    expect(message(page)).toContain(detail)
    expect(main(page)).not.toContain('批次已结束')
    expect(urls().slice(-3)).toEqual([
      '/api/admin/batches/7',
      '/api/admin/batches/7/participants?matchStatus=MANUAL&page=1&size=1',
      '/api/publications?batchId=7',
    ])

    await confirm(page, PUBLISH_AGAIN)
    await confirm(page, CLOSE)
    expect(main(page)).toContain('批次已结束')
  })

  describe('导出', () => {
    let downloads: ReturnType<typeof recordDownloads>
    beforeEach(() => {
      downloads = recordDownloads()
    })
    afterEach(() => {
      vi.restoreAllMocks()
    })

    it('以批次的 ID 命名文件，批次结束后也可以导出；导出期间不能再次点击（AC-73 ②）', async () => {
      let respond = (_response: FakeResponse) => {}
      const { page } = await openFinal(
        [finalVersion(1)],
        { [FILE]: () => new Promise<FakeResponse>((resolve) => (respond = resolve)) },
        closedBatch,
      )

      await click(button(page, EXPORT))
      expect(enabled(page)).toEqual([])
      respond({ status: 200, body: 'content' })
      await flushPromises()

      expect(downloads.map(({ name }) => name)).toEqual(['results-7.xlsx'])
      // The fake server only answers in JSON, hence the quotes
      expect(await downloads[0]!.blob.text()).toBe('"content"')
      expect(enabled(page)).toEqual([EXPORT])
    })

    const detail = '调剂结束后才能导出结果'
    it.each([
      [detail, problem(409, 'STAGE_CLOSED', { detail })],
      ['操作失败，请稍后重试', { status: 502 }],
    ])('服务器拒绝时提示“%s”，不保存文件（AC-73 ①）', async (text, response) => {
      const { page } = await openFinal([], { [FILE]: () => response })

      await click(button(page, EXPORT))

      expect(message(page)).toBe(text)
      expect(downloads).toEqual([])
    })
  })
})
