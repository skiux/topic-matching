import { describe, expect, it } from 'vitest'
import type { DOMWrapper } from '@vue/test-utils'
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
import type { Publication } from '@/api/publications'
import { inFirstRound } from './batchData'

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

const VERSION_1 = '第 1 轮双选结果，第 1 版，2027-03-11 09:00'
const VERSION_2 = '第 1 轮双选结果，第 2 版，2027-03-12 09:00'
const PUBLISH = '发布第 1 轮公示'

/**
 * @param publications the latest first, like those of the server
 * @param respond the answer to the request to publish the first round
 */
async function openPublications(
  publications: Publication[],
  respond: () => FakeResponse = () => problem(500, 'INTERNAL_ERROR'),
  batch = inSecondRound,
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
    'POST /api/admin/rounds/1/publications': respond,
  })
  const page = await openApp('/admin/batches/7/publications')
  return { page, writes: () => requests.filter(({ method }) => method !== 'GET') }
}

async function publish(page: Page) {
  await click(button(page, PUBLISH))
  await click(button(page, '确定'))
}

const main = (page: Page) => page.get('main').text()
const chosen = (page: Page) => page.get('.el-select').text()
const message = (page: Page) => page.get('[role="alert"]').text()

describe('管理员发布公示', () => {
  it('双选轮结算后才能发布，之前说明原因；调剂轮没有发布按钮（AC-63 ①）', async () => {
    const { page } = await openPublications([])

    expect(main(page)).toMatch(/发布第 1 轮公示\s*发布第 2 轮公示\s*结算后可以发布\s*暂无公示/)
    const buttons = page.findAll<HTMLButtonElement>('main button')
    expect(buttons.map(({ element }) => element.disabled)).toEqual([false, true])
  })

  it('确认后发布，并显示新的版本（AC-63 ②）', async () => {
    const publications = [version(1)]
    const { page, writes } = await openPublications(publications, () => {
      publications.unshift(version(2))
      return { status: 200, body: version(2) }
    })

    await click(button(page, PUBLISH))
    expect(page.get('.el-message-box').text()).toContain(
      '公示对本批次的全部学生和教师可见，发布后不能撤回，之后的修改只能发布新版本',
    )
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes()).toHaveLength(1)
    expect(chosen(page)).toBe(VERSION_2)
    expect(page.findAll('tbody td').map((cell) => cell.text())).toEqual([
      '2023002',
      '张三',
      '软件工程',
      '软工 1 班',
      '选题系统',
      '李老师',
      '第 1 轮双选',
    ])
    expect(page.find('[role="alert"]').exists()).toBe(false)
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

    await publish(page)

    expect(message(page)).toBe('第 1 轮的结果没有变化，没有产生新版本')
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

    await publish(page)

    expect(message(page)).toContain('当前阶段不允许此操作')
    expect(button(page, PUBLISH).element.disabled).toBe(true)
    expect(main(page)).toContain('批次已结束，不能再发布')
    expect(chosen(page)).toBe(VERSION_1)
  })
})
