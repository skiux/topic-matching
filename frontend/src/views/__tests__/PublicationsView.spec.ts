import { describe, expect, it } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import type { Publication } from '@/api/publications'
import {
  choose,
  click,
  fakeServer,
  field,
  openApp,
  problem,
  type FakeResponse,
} from '@/__tests__/testApp'

type Page = DOMWrapper<Element>
type Admission = Publication['admissions'][number]

const admission = (fields: Partial<Admission> = {}): Admission => ({
  studentNo: '2023001',
  studentName: '张三',
  majorName: '软件工程',
  className: '软工 1 班',
  topicTitle: '选题系统',
  teacherName: '李老师',
  source: 'DUAL_SELECTION',
  roundNo: 1,
  ...fields,
})

/** More than two pages, from 2023001 to 2023120 */
const MANY = Array.from({ length: 120 }, (_, i) => admission({ studentNo: `${2023001 + i}` }))

/** Published at 09:00 in Shanghai on 11 March if the id is 1, a day later if it is 2 and so on */
const publication = (
  id: number,
  roundNo: number | null,
  versionNo: number,
  admissions = [admission()],
): Publication => ({
  publication: { id, roundNo, versionNo, publishedAt: `2027-03-1${id}T01:00:00Z` },
  allocationRuns: roundNo === null ? 2 : null,
  admissions,
})

const VERSION_1 = '第 1 轮双选结果，第 1 版，2027-03-11 09:00'
const VERSION_2 = '第 1 轮双选结果，第 2 版，2027-03-12 09:00'
const OUTDATED = '已有更新的版本'

/** @param publications the latest first, like those of the server */
async function openPublications(
  publications: Publication[],
  handlers: Record<string, () => FakeResponse | Promise<FakeResponse>> = {},
  role: 'STUDENT' | 'TEACHER' = 'STUDENT',
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'user', role } }),
    'GET /api/publications': () => ({
      status: 200,
      body: publications.map((other) => other.publication),
    }),
    ...Object.fromEntries(
      publications.map((body) => [
        `GET /api/publications/${body.publication.id}`,
        () => ({ status: 200, body }),
      ]),
    ),
    ...handlers,
  })
  const page = await openApp(`/${role.toLowerCase()}/batches/7/publications`)
  const urls = () => requests.map(({ url }) => url).filter((url) => url.includes('/publications'))
  return { page, urls }
}

const main = (page: Page) => page.get('main').text()
const chosen = (page: Page) => page.get('.el-select').text()
const texts = (found: Page[]) => found.map((cell) => cell.text())
/** @param number counted from 1 */
const column = (page: Page, number: number) => texts(page.findAll(`tbody td:nth-child(${number})`))
const nextPage = (page: Page) => click(page.get('.el-pagination .btn-next'))
const search = (page: Page, text: string) =>
  field(page, '学号、姓名、题目或教师包含').setValue(text)

describe('学生和教师查看公示', () => {
  it.each(['STUDENT', 'TEACHER'] as const)(
    '%s 打开时看到最新的公示：学号、姓名、专业、班级、题目、指导教师、来源和人数（AC-63 ②）',
    async (role) => {
      const admissions = [
        admission({ roundNo: 2 }),
        admission({ studentNo: '2023002', topicTitle: '<b>=1+1</b>', roundNo: 2 }),
      ]
      const { page, urls } = await openPublications(
        [publication(3, 2, 1, admissions), publication(1, 1, 1)],
        {},
        role,
      )

      expect(urls()).toEqual(['/api/publications?batchId=7', '/api/publications/3'])
      expect(chosen(page)).toBe('第 2 轮双选结果，第 1 版，2027-03-13 09:00')
      expect(main(page)).toContain('2027-03-13 09:00（北京时间）发布')
      expect(main(page)).toContain('共 2 人')
      expect(page.findAll('tr').map((row) => texts(row.findAll('th, td')))).toEqual([
        ['学号', '姓名', '专业', '班级', '题目', '指导教师', '来源'],
        ['2023001', '张三', '软件工程', '软工 1 班', '选题系统', '李老师', '第 2 轮双选'],
        ['2023002', '张三', '软件工程', '软工 1 班', '<b>=1+1</b>', '李老师', '第 2 轮双选'],
      ])
    },
  )

  it('选择旧版本时显示它的内容，并说明已有更新的版本；各轮的最新版本没有这一说明', async () => {
    const { page } = await openPublications([
      publication(3, 2, 1),
      publication(2, 1, 2, [admission({ studentName: '李四' })]),
      publication(1, 1, 1, [admission({ studentName: '王五' })]),
    ])
    expect(main(page)).not.toContain(OUTDATED)

    await choose(page, '公示', VERSION_2)
    expect(column(page, 2)).toEqual(['李四'])
    expect(main(page)).not.toContain(OUTDATED)

    await choose(page, '公示', VERSION_1)
    expect(chosen(page)).toBe(VERSION_1)
    expect(column(page, 2)).toEqual(['王五'])
    expect(main(page)).toContain(OUTDATED)
  })

  it('没有轮次的公示是最终结果，含调剂和人工的录取', async () => {
    const { page } = await openPublications([
      publication(4, null, 1, [
        admission(),
        admission({ source: 'ALLOCATION', roundNo: null }),
        admission({ source: 'MANUAL', roundNo: null }),
        admission({ source: 'PRE_ASSIGNED', roundNo: null }),
      ]),
    ])

    expect(chosen(page)).toBe('最终结果，第 1 版，2027-03-14 09:00')
    expect(column(page, 7)).toEqual(['第 1 轮双选', '调剂', '人工', '人工（预分配）'])
  })

  it('最终公示列出调剂的运行次数；没有运行过时不列出，轮次公示没有这一项（AC-72 ②）', async () => {
    const skipped = { ...publication(4, null, 1), allocationRuns: 0 }
    const { page } = await openPublications([
      publication(5, null, 2),
      skipped,
      publication(1, 1, 1),
    ])

    expect(main(page)).toContain('调剂共运行 2 次')
    await choose(page, '公示', '最终结果，第 1 版，2027-03-14 09:00')
    expect(main(page)).not.toContain('调剂共运行')
    await choose(page, '公示', VERSION_1)
    expect(main(page)).not.toContain('调剂共运行')
  })

  it('按学号、姓名、题目或教师查找，不区分大小写，人数是符合条件的人数', async () => {
    const { page } = await openPublications([
      publication(1, 1, 1, [
        admission({ studentNo: 'S001', studentName: '张三', topicTitle: 'Java 性能分析' }),
        admission({ studentNo: 'S002', studentName: '李四', teacherName: '王老师' }),
      ]),
    ])

    await search(page, ' s002 ')
    expect(column(page, 2)).toEqual(['李四'])
    expect(page.get('main form').text()).toContain('共 1 人')
    await search(page, '张三')
    expect(column(page, 2)).toEqual(['张三'])
    await search(page, 'java')
    expect(column(page, 2)).toEqual(['张三'])
    await search(page, '王老师')
    expect(column(page, 2)).toEqual(['李四'])
    await search(page, '软件工程')
    expect(main(page)).toContain('没有符合条件的学生')
  })

  it('每页 50 人；查找或换一份公示后回到第一页；翻页和查找不再请求服务器', async () => {
    const { page, urls } = await openPublications([
      publication(2, 1, 2, MANY),
      publication(1, 1, 1, MANY),
    ])
    expect(main(page)).toContain('共 120 人')
    expect(column(page, 1)).toHaveLength(50)
    await nextPage(page)
    await nextPage(page)
    expect(column(page, 1)).toEqual(MANY.slice(100).map(({ studentNo }) => studentNo))

    await search(page, '20230')
    expect(main(page)).toContain('共 99 人')
    expect(column(page, 1)[0]).toBe('2023001')
    expect(urls()).toHaveLength(2)

    await nextPage(page)
    await choose(page, '公示', VERSION_1)
    expect(column(page, 1)[0]).toBe('2023001')
  })

  it('重新获得焦点时刷新列表，正在看的公示和页码不变', async () => {
    const publications = [publication(1, 1, 1, MANY)]
    const { page } = await openPublications(publications)
    await nextPage(page)

    publications.unshift(publication(2, 1, 2))
    window.dispatchEvent(new Event('focus'))
    await flushPromises()

    expect(chosen(page)).toBe(VERSION_1)
    expect(main(page)).toContain(OUTDATED)
    expect(column(page, 1)[0]).toBe('2023051')
  })

  it('较早选择的公示迟到时，不覆盖最后的选择', async () => {
    let answer!: (response: FakeResponse) => void
    const late = new Promise<FakeResponse>((resolve) => (answer = resolve))
    const { page } = await openPublications(
      [publication(3, 1, 3), publication(2, 1, 2), publication(1, 1, 1)],
      { 'GET /api/publications/1': () => late },
    )

    await choose(page, '公示', VERSION_1)
    await choose(page, '公示', VERSION_2)
    answer({ status: 200, body: publication(1, 1, 1) })
    await flushPromises()

    expect(chosen(page)).toBe(VERSION_2)
  })

  it('没有公示时说明暂无公示', async () => {
    const { page } = await openPublications([])

    expect(main(page)).toContain('暂无公示')
    expect(page.find('table').exists()).toBe(false)
  })

  it('加载失败时提示原因，不显示“暂无公示”', async () => {
    const { page } = await openPublications([], {
      'GET /api/publications': () => problem(403, 'ACCESS_DENIED'),
    })

    expect(page.get('[role="alert"]').text()).toContain('没有权限执行此操作')
    expect(main(page)).not.toContain('暂无公示')
  })
})
