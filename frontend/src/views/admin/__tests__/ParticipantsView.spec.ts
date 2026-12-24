import { describe, expect, it, vi } from 'vitest'
import type { DOMWrapper } from '@vue/test-utils'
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
import type { BatchDetails } from '@/api/batches'
import type { Participant } from '@/api/participants'
import { inFirstRound, started } from './batchData'
import { errorRows, importFile, invalidFile } from './importData'

const PATH = '/api/admin/batches/7/participants'
const SOFTWARE = { id: 1, name: '软件工程' }
const NETWORK = { id: 2, name: '网络工程' }
const SECURITY = { id: 3, name: '信息安全' }

const participant = (studentId: number, changes: Partial<Participant> = {}): Participant => ({
  studentId,
  studentNo: `202300${studentId}`,
  name: `学生${studentId}`,
  className: '软工 1 班',
  major: SOFTWARE,
  presentMajor: null,
  matchStatus: 'UNMATCHED',
  ...changes,
})

async function openParticipants({
  batch = started,
  items = [participant(1)],
  handlers = {},
}: {
  batch?: () => BatchDetails
  items?: Participant[]
  handlers?: Record<string, () => FakeResponse>
} = {}) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: batch() }),
    'GET /api/admin/majors': () => ({ status: 200, body: [SOFTWARE, NETWORK, SECURITY] }),
    [`GET ${PATH}`]: () => ({ status: 200, body: { items, total: 45 } }),
    ...handlers,
  })
  const page = await openApp('/admin/batches/7/participants')
  return {
    page,
    lists: () => requests.map(({ url }) => url).filter((url) => url.startsWith(`${PATH}?`)),
    writes: () => requests.filter(({ method }) => method !== 'GET'),
  }
}

const rows = (page: DOMWrapper<Element>) => page.findAll('.el-table:not(.el-table--small) tbody tr')

describe('参与名单', () => {
  it('显示名单、匹配状态和流水的链接；人员的专业与名单中的不同时一并显示', async () => {
    const { page } = await openParticipants({
      items: [participant(1), participant(2, { presentMajor: NETWORK, matchStatus: 'MATCHED' })],
    })

    const texts = rows(page).map((row) => row.findAll('td').map((cell) => cell.text()))
    expect(texts[0]!.slice(0, 5)).toEqual(['2023001', '学生1', '软工 1 班', '软件工程', '未匹配'])
    expect(texts[1]![3]).toMatch(/^软件工程\s*人员现为 网络工程$/)
    expect(texts[1]![4]).toBe('已匹配')
    expect(page.findAll('tbody .el-tag').map((tag) => tag.attributes('title'))).toEqual([
      'UNMATCHED',
      'MATCHED',
    ])
    const log = rows(page)[1]!.get('a')
    expect(log.text()).toBe('流水')
    expect(log.attributes('href')).toBe('/admin/batches/7/logs?studentNo=2023002')
  })

  it('按学号或姓名、专业和匹配状态筛选，在服务端分页', async () => {
    const { page, lists } = await openParticipants()

    await field(page, '学号或姓名包含').setValue(' 张 ')
    await choose(page, '名单中的专业', '网络工程')
    await choose(page, '匹配状态', '已匹配')
    await click(button(page, '查询'))
    await click(page.get('.el-pagination .btn-next'))

    const filter = `keyword=${encodeURIComponent('张')}&majorId=2&matchStatus=MATCHED`
    expect(lists()).toEqual([
      `${PATH}?page=1&size=20`,
      `${PATH}?${filter}&page=1&size=20`,
      `${PATH}?${filter}&page=2&size=20`,
    ])
  })

  it('批次的各页面互相链接', async () => {
    const { page } = await openParticipants()
    const links = page.findAll('main nav a')

    expect(links.map((link) => [link.text(), link.attributes('href')])).toEqual([
      ['批次设置', '/admin/batches/7'],
      ['参与名单', '/admin/batches/7/participants'],
      ['名额与供需', '/admin/batches/7/quotas'],
      ['题目', '/admin/batches/7/topics'],
      ['统计', '/admin/batches/7/statistics'],
      ['调剂', '/admin/batches/7/allocation'],
      ['人工兜底', '/admin/batches/7/fallback'],
      ['公示与结束', '/admin/batches/7/publications'],
      ['流水', '/admin/batches/7/logs'],
    ])
    expect(page.get('nav [aria-current="page"]').text()).toBe('参与名单')
  })
})

describe('导入名单', () => {
  it('成功后显示人数并刷新名单', async () => {
    const { page, lists } = await openParticipants({
      handlers: {
        [`POST ${PATH}/import`]: () => ({ status: 200, body: { added: 3, unchanged: 1 } }),
      },
    })

    await importFile(page)

    expect(page.get('[role="status"]').text()).toBe('导入完成：加入 3 人，1 人原来就在名单中。')
    expect(lists()).toHaveLength(2)
  })

  it('文件被拒绝时列出全部错误（AC-46）', async () => {
    const { page } = await openParticipants({
      handlers: { [`POST ${PATH}/import`]: invalidFile },
    })

    await importFile(page)

    expect(errorRows(page).map(([row]) => row)).toEqual(['整个文件', '3', '5'])
  })
})

describe('补充和删除', () => {
  it('第一轮填报开始后可以按学号补充学生，须填原因（AC-51）', async () => {
    const { page, writes, lists } = await openParticipants({
      batch: () => inFirstRound('FILLING'),
      handlers: { [`POST ${PATH}`]: () => ({ status: 201, body: participant(9) }) },
    })

    await click(button(page, '补充学生'))
    const dialog = page.get('[role="dialog"]')
    await field(dialog, '学号').setValue('2023009')
    await click(button(dialog, '提交'))
    expect(writes()).toHaveLength(0)
    await field(dialog, '原因').setValue('转入本专业')
    await click(button(dialog, '提交'))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({ studentNo: '2023009', reason: '转入本专业' })
    expect(lists()).toHaveLength(2)
    expect(page.find('[role="dialog"]').exists()).toBe(false)
    expect(page.get('.el-message').text()).toBe('学生已加入参与名单')
  })

  it('补充已由本人加入的学生时（200），说明没有变化', async () => {
    const { page } = await openParticipants({
      handlers: { [`POST ${PATH}`]: () => ({ status: 200, body: participant(1) }) },
    })

    await click(button(page, '补充学生'))
    const dialog = page.get('[role="dialog"]')
    await field(dialog, '学号').setValue('2023001')
    await field(dialog, '原因').setValue('补录')
    await click(button(dialog, '提交'))

    expect(page.get('.el-message').text()).toBe('学生已在参与名单中，没有变化')
  })

  it('服务器拒绝原因时，提示显示在字段旁，输入保留', async () => {
    const { page } = await openParticipants({
      handlers: {
        [`POST ${PATH}`]: () =>
          problem(400, 'VALIDATION_FAILED', { errors: [{ field: 'reason', reason: '不能为空' }] }),
      },
    })

    await click(button(page, '补充学生'))
    const dialog = page.get('[role="dialog"]')
    await field(dialog, '学号').setValue('2023009')
    await field(dialog, '原因').setValue(' ')
    await click(button(dialog, '提交'))

    await vi.waitFor(() => expect(dialog.text()).toContain('不能为空'))
    expect(field(dialog, '学号').element.value).toBe('2023009')
  })

  it('确认后删除，并刷新名单', async () => {
    const { page, writes, lists } = await openParticipants({
      handlers: { [`DELETE ${PATH}/1`]: () => ({ status: 204 }) },
    })

    await click(button(rows(page)[0]!, '删除'))
    expect(page.text()).toContain('确定把 2023001 学生1 从本批次的参与名单中删除吗？')
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes()).toHaveLength(1)
    expect(lists()).toHaveLength(2)
  })

  it('第一轮填报开始后不能导入和删除，并说明原因（AC-51）', async () => {
    const { page } = await openParticipants({ batch: () => inFirstRound('FILLING') })

    expect(page.find('input[type="file"]').exists()).toBe(false)
    expect(rows(page)[0]!.text()).not.toContain('删除')
    const reason = '第一轮填报已经开始，不能再导入或删除参与学生。'
    expect(page.findAll('p').map((found) => found.text())).toContain(reason)
    expect(button(page, '补充学生').element.disabled).toBe(false)
  })

  it('第一轮填报在此期间开始时（409）提示原因并重新加载', async () => {
    let batch = started()
    const detail = '第一轮填报已经开始，不能导入或删除参与学生'
    const { page } = await openParticipants({
      batch: () => batch,
      handlers: {
        [`DELETE ${PATH}/1`]: () =>
          problem(409, 'STAGE_CLOSED', { title: '当前阶段不允许此操作', detail }),
      },
    })

    await click(button(rows(page)[0]!, '删除'))
    batch = inFirstRound('FILLING')
    await click(button(page, '确定'))

    expect(page.get('[role="alert"]').text()).toContain(detail)
    expect(rows(page)[0]!.text()).not.toContain('删除')
  })
})

describe('标记和取消排除', () => {
  const status = (page: DOMWrapper<Element>) => rows(page)[0]!.findAll('td')[4]!.text()

  it.each(['UNMATCHED', 'MANUAL'] as const)(
    '标记 %s 的学生退出，须填写原因，说明志愿会被取消（AC-71 ①）',
    async (matchStatus) => {
      const items = [participant(1, { matchStatus })]
      const { page, writes } = await openParticipants({
        batch: () => inFirstRound('FILLING'),
        items,
        handlers: {
          [`POST ${PATH}/1/exclude`]: () => {
            items[0] = participant(1, { matchStatus: 'EXCLUDED' })
            return { status: 200, body: items[0] }
          },
        },
      })

      await click(button(rows(page)[0]!, '标记排除'))
      const dialog = page.get('[role="dialog"]')
      expect(dialog.text()).toContain('标记排除：2023001 学生1')
      expect(dialog.text()).toContain('该生已提交的志愿会被取消，之后不参加本批次')
      await click(button(dialog, '确认排除'))
      expect(writes()).toHaveLength(0)
      await field(dialog, '原因').setValue('休学')
      await click(button(dialog, '确认排除'))

      expect(writes().map(({ body }) => JSON.parse(body!))).toEqual([{ reason: '休学' }])
      expect(page.find('[role="dialog"]').exists()).toBe(false)
      expect(status(page)).toBe('已排除')
    },
  )

  it('取消排除须填写原因，说明已取消的志愿不恢复（AC-71 ④）', async () => {
    const items = [participant(1, { matchStatus: 'EXCLUDED' })]
    const { page, writes } = await openParticipants({
      batch: () => inFirstRound('FILLING'),
      items,
      handlers: {
        [`POST ${PATH}/1/readmit`]: () => {
          items[0] = participant(1)
          return { status: 200, body: items[0] }
        },
      },
    })

    await click(button(rows(page)[0]!, '取消排除'))
    const dialog = page.get('[role="dialog"]')
    expect(dialog.text()).toContain('学生重新参加本批次，已取消的志愿不恢复')
    await field(dialog, '原因').setValue('复学')
    await click(button(dialog, '提交'))

    expect(writes().map(({ body }) => JSON.parse(body!))).toEqual([{ reason: '复学' }])
    expect(status(page)).toBe('未匹配')
  })

  it('已匹配的学生不能标记排除或删除，说明须先解除录取（AC-71 ③）', async () => {
    const { page } = await openParticipants({ items: [participant(1, { matchStatus: 'MATCHED' })] })

    expect(rows(page)[0]!.text()).not.toMatch(/退出|删除/)
    expect(page.text()).toContain('已匹配的学生须先在“人工兜底”页面解除录取，才能删除或标记排除')
  })

  it('标记时学生已被录取（409），显示原因，关闭对话框并刷新名单（AC-71 ③）', async () => {
    const items = [participant(1)]
    const detail = '学生已有录取，解除后才能标记为退出'
    const { page } = await openParticipants({
      batch: () => inFirstRound('PROCESSING_1'),
      items,
      handlers: {
        [`POST ${PATH}/1/exclude`]: () => {
          items[0] = participant(1, { matchStatus: 'MATCHED' })
          return problem(409, 'INVALID_STATE_TRANSITION', { detail })
        },
      },
    })

    await click(button(rows(page)[0]!, '标记排除'))
    await field(page, '原因').setValue('休学')
    await click(button(page, '确认排除'))

    expect(page.get('[role="alert"]').text()).toContain(detail)
    expect(page.find('[role="dialog"]').exists()).toBe(false)
    expect(status(page)).toBe('已匹配')
  })

  it('调剂冻结期间不能取消排除，并说明原因（AC-66）', async () => {
    const { page } = await openParticipants({
      batch: () => ({
        ...inFirstRound('CLOSED'),
        currentStage: { roundNo: 2, stage: 'FROZEN' },
      }),
      items: [participant(1, { matchStatus: 'EXCLUDED' })],
    })

    expect(button(rows(page)[0]!, '取消排除').element.disabled).toBe(true)
    expect(page.text()).toContain('调剂冻结期间不能修改')
  })
})

describe('更正专业', () => {
  async function openDialog(options: Parameters<typeof openParticipants>[0] = {}) {
    const opened = await openParticipants(options)
    await click(button(rows(opened.page)[0]!, '更正专业'))
    return { ...opened, dialog: opened.page.get('[role="dialog"]') }
  }

  it('更正名单中的专业，须选择专业并填写原因（AC-51）', async () => {
    const { page, dialog, writes, lists } = await openDialog({
      handlers: {
        [`POST ${PATH}/1/correct-major`]: () => ({ status: 200, body: participant(1) }),
      },
    })
    expect(dialog.text()).toContain('人员的专业在加入批次时复制到名单')
    expect(button(dialog, '提交').element.disabled).toBe(true)

    await choose(page, '改为（现为 软件工程）', '网络工程')
    await field(dialog, '原因').setValue('学籍更正')
    await click(button(dialog, '提交'))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({ majorId: 2, reason: '学籍更正' })
    expect(lists()).toHaveLength(2)
    expect(page.find('[role="dialog"]').exists()).toBe(false)
  })

  it('更正人员的专业（AC-50）', async () => {
    const { page, dialog, writes } = await openDialog({
      items: [participant(1, { presentMajor: NETWORK })],
      handlers: { 'POST /api/admin/students/1/correct-major': () => ({ status: 200, body: {} }) },
    })

    await dialog.get('input[type="radio"][value="person"]').setValue()
    await choose(page, '改为（现为 网络工程）', '信息安全')
    await field(dialog, '原因').setValue('转专业')
    await click(button(dialog, '提交'))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({ majorId: 3, reason: '转专业' })
  })

  it('第一轮开始后，已有录取的学生只能更正人员的专业，并说明原因（AC-51）', async () => {
    const { dialog } = await openDialog({
      batch: () => inFirstRound('CONFIRMING'),
      items: [participant(1, { matchStatus: 'MATCHED' })],
    })
    const target = (value: string) => dialog.get<HTMLInputElement>(`input[value="${value}"]`)

    expect(target('batch').element.disabled).toBe(true)
    expect(target('person').element.checked).toBe(true)
    expect(dialog.text()).toContain('学生已有录取，不能更正名单中的专业')
  })
})
