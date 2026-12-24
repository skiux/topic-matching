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
import { errorRows, importFile, invalidFile, recordDownloads, textOf } from './importData'

const STUDENTS = 'POST /api/admin/imports/students'
const TEACHERS = 'POST /api/admin/imports/teachers'

const imported = (...usernames: string[]): FakeResponse => ({
  status: 200,
  body: {
    created: usernames.length,
    updated: 2,
    unchanged: 5,
    accounts: usernames.map((username) => ({ username, name: '=1+1', password: `pw-${username}` })),
  },
})

async function openImports(
  handlers: Record<string, () => FakeResponse | Promise<FakeResponse>> = {},
) {
  let majors = [{ id: 1, name: '软件工程' }]
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/majors': () => ({ status: 200, body: majors }),
    'POST /api/admin/majors': ({ body }) => {
      majors = [...majors, { id: 2, ...JSON.parse(body!) }]
      return { status: 201, body: majors[1] }
    },
    ...handlers,
  })
  const page = await openApp('/admin/imports')
  return { page, writes: () => requests.filter(({ method }) => method === 'POST') }
}

const leave = (page: DOMWrapper<Element>) =>
  click(page.findAll('nav a').find((link) => link.text() === '批次')!)

/** Whether the browser would ask before it closes the tab */
const asksBeforeClosing = () =>
  !window.dispatchEvent(new Event('beforeunload', { cancelable: true }))

let downloads: ReturnType<typeof recordDownloads>
beforeEach(() => {
  downloads = recordDownloads()
  vi.spyOn(window, 'addEventListener')
})

afterEach(() => {
  // The pages of earlier tests are never unmounted
  for (const [type, listener] of vi.mocked(window.addEventListener).mock.calls) {
    if (type === 'beforeunload') window.removeEventListener(type, listener)
  }
  vi.restoreAllMocks()
})

describe('人员导入', () => {
  it('下载带 BOM 和表头的模板', async () => {
    const { page } = await openImports()

    for (const found of page.findAll('button').filter((other) => other.text() === '下载模板')) {
      await click(found)
    }

    expect(downloads.map(({ name }) => name)).toEqual([
      'students-template.csv',
      'teachers-template.csv',
    ])
    expect(await textOf(downloads[0]!.blob)).toBe('\uFEFF学号,姓名,专业,班级\r\n')
    expect(await textOf(downloads[1]!.blob)).toBe('\uFEFF工号,姓名,职称,研究方向\r\n')
  })

  it('选择文件后显示它的名称，导入后须重新选择', async () => {
    const { page } = await openImports({ [STUDENTS]: () => imported() })
    const form = page.findAll('form').find((found) => found.find('input[type="file"]').exists())!
    expect(form.text()).toContain('未选择文件')

    const input = form.get('input[type="file"]')
    const files = [new File(['content'], 'students.csv')]
    Object.defineProperty(input.element, 'files', { value: files, configurable: true })
    await input.trigger('change')
    expect(form.text()).toContain('students.csv')

    await form.trigger('submit')
    await flushPromises()
    expect(form.text()).toContain('未选择文件')
  })

  it('文件被拒绝时列出全部错误的行号、列和原因，文件级错误在最前（AC-46）', async () => {
    const { page } = await openImports({ [STUDENTS]: invalidFile })

    await importFile(page, 0, 'students.csv')

    expect(page.text()).toContain('students.csv 有 3 处错误，没有导入任何内容')
    expect(errorRows(page)).toEqual([
      ['整个文件', '—', '第 1 行缺少表头“班级”'],
      ['3', '学号', '与第 2 行重复'],
      ['5', '专业', '系统中没有这个专业'],
    ])
  })

  it('错误很多时分页显示', async () => {
    const errors = Array.from({ length: 101 }, (_, i) => ({
      row: i + 2,
      field: '专业',
      reason: '不能为空',
    }))
    const { page } = await openImports({
      [STUDENTS]: () => problem(400, 'IMPORT_INVALID', { errors }),
    })

    await importFile(page)
    expect(errorRows(page)).toHaveLength(100)
    await click(page.get('.el-pagination .btn-next'))

    expect(errorRows(page)).toEqual([['102', '专业', '不能为空']])
  })

  it('文件过大等其他错误直接提示原因', async () => {
    const detail = '文件不能超过 2 MB'
    const { page } = await openImports({
      [STUDENTS]: () => problem(400, 'VALIDATION_FAILED', { title: '请求参数不合法', detail }),
    })

    await importFile(page)

    expect(page.get('[role="alert"]').text()).toContain(detail)
  })

  it('导入期间说明需要等待，离开会先询问；完成后显示各类人数（AC-50）', async () => {
    let respond = (_response: FakeResponse) => {}
    const { page, writes } = await openImports({
      [TEACHERS]: () => new Promise<FakeResponse>((resolve) => (respond = resolve)),
    })

    const file = await importFile(page, 1)
    expect(page.text()).toContain('新账号较多时需要几分钟')
    expect(asksBeforeClosing()).toBe(true)
    respond(imported('t01'))
    await flushPromises()

    expect((writes()[0]!.body as unknown as FormData).get('file')).toEqual(file)
    expect(page.text()).not.toContain('正在导入')
    expect(page.get('[role="status"]').text()).toBe(
      '导入完成：新建 1 人，更新 2 人，没有变化 5 人。',
    )
  })
})

describe('初始密码清单', () => {
  it('包含本页各次导入的新账号，单元格不会成为公式（AC-52）', async () => {
    const answers = [imported('2023001'), imported('2023002')]
    const { page } = await openImports({ [STUDENTS]: () => answers.shift()! })

    await importFile(page)
    await importFile(page)
    await click(button(page, '下载初始密码清单（2 个账号）'))

    expect(downloads[0]!.name).toBe('students-passwords.csv')
    expect(await textOf(downloads[0]!.blob)).toBe(
      "\uFEFF用户名,姓名,初始密码\r\n2023001,'=1+1,pw-2023001\r\n2023002,'=1+1,pw-2023002\r\n",
    )
  })

  it('还没有下载时，离开页面或关闭标签页会先询问', async () => {
    const { page } = await openImports({ [STUDENTS]: () => imported('2023001') })
    expect(asksBeforeClosing()).toBe(false)
    await importFile(page)

    expect(asksBeforeClosing()).toBe(true)
    await leave(page)
    expect(page.text()).toContain('学生的初始密码清单还没有下载，离开后不能再取得')
    await click(button(page, '取消'))
    expect(location.pathname).toBe('/admin/imports')
    await vi.waitFor(() => expect(page.find('.el-message-box').exists()).toBe(false))

    await leave(page)
    await click(button(page, '确定'))
    expect(location.pathname).toBe('/admin/batches')
  })

  it('还没有下载时，退出前先询问，取消后仍是登录状态；确认后不再问第二次', async () => {
    let loggedOut = false
    const { page, writes } = await openImports({
      [STUDENTS]: () => imported('2023001'),
      'GET /api/auth/me': () =>
        loggedOut
          ? problem(401, 'UNAUTHENTICATED')
          : { status: 200, body: { username: 'admin', role: 'ADMIN' } },
      'POST /api/auth/logout': () => {
        loggedOut = true
        return { status: 204 }
      },
    })
    await importFile(page)

    await click(button(page, '退出'))
    expect(page.text()).toContain('学生的初始密码清单还没有下载，离开后不能再取得')
    await click(button(page, '取消'))
    expect(writes()).toHaveLength(1)
    expect(page.get('header').text()).toContain('admin（管理员）')
    await vi.waitFor(() => expect(page.find('.el-message-box').exists()).toBe(false))

    await click(button(page, '退出'))
    await click(button(page, '确定'))
    expect(location.pathname).toBe('/login')
    await vi.waitFor(() => expect(page.find('.el-message-box').exists()).toBe(false))
  })

  it('退出失败后仍在本页，之后导入的密码不会没有询问就丢失', async () => {
    const { page } = await openImports({
      [STUDENTS]: () => imported('2023001'),
      'POST /api/auth/logout': () => problem(500, 'INTERNAL_ERROR'),
    })
    await click(button(page, '退出'))
    await importFile(page)

    await leave(page)

    expect(location.pathname).toBe('/admin/imports')
    expect(page.text()).toContain('学生的初始密码清单还没有下载，离开后不能再取得')
  })

  it('询问时再次后退，确认后地址与页面一致', async () => {
    const { page } = await openImports({
      [STUDENTS]: () => imported('2023001'),
      'GET /api/admin/users': () => ({ status: 200, body: { items: [], total: 0 } }),
    })
    const visit = (title: string) =>
      click(page.findAll('nav a').find((link) => link.text() === title)!)
    const goBack = async () => {
      history.back()
      await new Promise((resolve) => setTimeout(resolve, 50))
    }
    await visit('账号')
    await visit('批次')
    await visit('人员导入')
    await importFile(page)

    await goBack()
    await goBack()
    await click(button(page, '确定'))

    await vi.waitFor(() => expect(page.find('h1').text()).toBe('账号'))
    expect(location.pathname).toBe('/admin/users')
  })

  it('导入期间会话因其他请求失效时，仍先询问，因为导入还会完成', async () => {
    let expired = false
    const { page } = await openImports({
      'GET /api/auth/me': () =>
        expired
          ? problem(401, 'UNAUTHENTICATED')
          : { status: 200, body: { username: 'admin', role: 'ADMIN' } },
      [STUDENTS]: () => new Promise<FakeResponse>(() => {}),
      'POST /api/admin/majors': () => problem(401, 'UNAUTHENTICATED'),
    })
    await importFile(page)

    expired = true
    await field(page, '新专业的名称').setValue('网络工程')
    await click(button(page, '新增专业'))

    expect(page.get('.el-message-box').text()).toContain('学生的导入还没有完成')
  })

  it('会话已失效而没有导入时，直接转到登录页', async () => {
    let expired = false
    const { page } = await openImports({
      'GET /api/auth/me': () =>
        expired
          ? problem(401, 'UNAUTHENTICATED')
          : { status: 200, body: { username: 'admin', role: 'ADMIN' } },
      [STUDENTS]: () => problem(401, 'UNAUTHENTICATED', { detail: '未登录或登录已失效' }),
    })

    expired = true
    await importFile(page)

    expect(location.pathname).toBe('/login')
    expect(page.find('.el-message-box').exists()).toBe(false)
    expect(page.get('.el-message').text()).toContain('未登录或登录已失效')
  })

  it('下载后可以直接离开', async () => {
    const { page } = await openImports({ [STUDENTS]: () => imported('2023001') })
    await importFile(page)

    await click(button(page, '下载初始密码清单（1 个账号）'))

    expect(asksBeforeClosing()).toBe(false)
    await leave(page)
    expect(location.pathname).toBe('/admin/batches')
  })
})

describe('专业', () => {
  it('新增后出现在列表中', async () => {
    const { page, writes } = await openImports()
    expect(page.get('main ul').text()).toBe('软件工程')

    await field(page, '新专业的名称').setValue('网络工程')
    await click(button(page, '新增专业'))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({ name: '网络工程' })
    expect(page.get('main ul').text()).toContain('网络工程')
  })

  it('重名时，原因显示在字段旁', async () => {
    const { page } = await openImports({
      'POST /api/admin/majors': () =>
        problem(400, 'VALIDATION_FAILED', { errors: [{ field: 'name', reason: '专业已存在' }] }),
    })

    await field(page, '新专业的名称').setValue('软件工程')
    await click(button(page, '新增专业'))

    await vi.waitFor(() => expect(page.get('main form').text()).toContain('专业已存在'))
  })
})
