import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import { button, fakeServer, field, openApp, problem, type FakeResponse } from '@/__tests__/testApp'

type Page = DOMWrapper<Element>

const user = (id: number, username: string, role: string, enabled = true) => ({
  id,
  username,
  role,
  enabled,
  createdAt: '2026-12-20T16:30:00Z',
})

const USERS = [user(1, 'admin', 'ADMIN'), user(2, '20230001', 'STUDENT'), user(3, 't01', 'TEACHER')]
const PASSWORD = 'k7RmWq2xHdTn9p'

async function openAccounts(
  handlers: Record<string, () => FakeResponse> = {},
  items: () => unknown[] = () => USERS,
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/users': () => ({ status: 200, body: { items: items(), total: 45 } }),
    ...handlers,
  })
  const page = await openApp('/admin/users')
  return {
    page,
    lists: () => requests.map(({ url }) => url).filter((url) => url.includes('/admin/users?')),
    writes: () => requests.filter(({ method }) => method === 'POST'),
  }
}

const rows = (page: Page) => page.findAll('tbody tr')

const rowButton = (page: Page, row: number, text: string) => button(rows(page)[row]!, text)

const leave = (page: Page) => click(page.findAll('nav a').find((link) => link.text() === '批次')!)

async function click(found: Pick<Page, 'trigger'>) {
  await found.trigger('click')
  await flushPromises()
}

describe('账号列表', () => {
  it('显示角色、状态和创建时间，菜单中有账号页', async () => {
    const { page } = await openAccounts({}, () => [user(4, 't02', 'TEACHER', false)])

    expect(page.get('nav[aria-label="主导航"] [aria-current]').text()).toBe('账号')
    expect(
      rows(page)[0]!
        .findAll('td')
        .slice(0, 4)
        .map((cell) => cell.text()),
    ).toEqual(['t02', '教师', '已停用', '2026-12-21 00:30'])
    expect(
      rows(page)[0]!
        .findAll('button')
        .map((found) => found.text()),
    ).toEqual(['重置密码'])
  })

  it('按用户名和角色查询，在服务端分页；换页沿用已提交的条件，重新查询回到第一页', async () => {
    const { page, lists } = await openAccounts()

    await field(page, '用户名包含').setValue(' 2023&x ')
    await page.get('input[type="radio"][value="STUDENT"]').setValue()
    await page.findAll('form')[1]!.trigger('submit')
    await flushPromises()
    await field(page, '用户名包含').setValue('not submitted')
    await click(page.get('.el-pagination .btn-next'))
    await field(page, '用户名包含').setValue('')
    await page.findAll('form')[1]!.trigger('submit')
    await flushPromises()

    expect(lists()).toEqual([
      '/api/admin/users?page=1&size=20',
      '/api/admin/users?username=2023%26x&role=STUDENT&page=1&size=20',
      '/api/admin/users?username=2023%26x&role=STUDENT&page=2&size=20',
      '/api/admin/users?role=STUDENT&page=1&size=20',
    ])
    expect(page.get('.el-pagination').text()).toContain('45')
  })
})

describe('新建管理员', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('确认后新建，新密码只显示一次，可以复制，关闭后不再出现（AC-52）', async () => {
    const writeText = vi.fn<(text: string) => Promise<void>>().mockResolvedValue()
    vi.stubGlobal('navigator', { ...navigator, clipboard: { writeText } })
    const { page, writes, lists } = await openAccounts({
      'POST /api/admin/users': () => ({
        status: 201,
        body: { user: user(9, 'office', 'ADMIN'), password: PASSWORD },
      }),
    })

    await field(page, '新管理员的用户名').setValue('office')
    await page.findAll('form')[0]!.trigger('submit')
    await flushPromises()
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(JSON.parse(writes()[0]!.body!)).toEqual({ username: 'office' })
    expect(lists()).toHaveLength(2)
    expect(page.text()).toContain('账号：office')
    expect(page.get('code').text()).toBe(PASSWORD)
    expect(page.text()).toContain('密码只显示这一次，关闭后不能再查看')

    await click(button(page, '复制密码'))
    expect(writeText).toHaveBeenCalledWith(PASSWORD)
    expect(page.text()).toContain('已复制')

    await click(button(page, '已保存，关闭'))
    expect(document.body.innerHTML).not.toContain(PASSWORD)
  })

  it('用户名已被使用时，原因显示在字段旁，输入保留', async () => {
    const { page } = await openAccounts({
      'POST /api/admin/users': () =>
        problem(400, 'VALIDATION_FAILED', {
          title: '请求参数不合法',
          detail: '用户名已被使用',
          errors: [{ field: 'username', reason: '与已有账号重复' }],
        }),
    })

    await field(page, '新管理员的用户名').setValue('admin')
    await page.findAll('form')[0]!.trigger('submit')
    await flushPromises()
    await click(button(page, '确定'))

    await vi.waitFor(() => expect(page.findAll('form')[0]!.text()).toContain('与已有账号重复'))
    expect(page.text()).toContain('用户名已被使用')
    expect(field(page, '新管理员的用户名').element.value).toBe('admin')
  })
})

describe('重置密码', () => {
  it('确认后重置并显示新密码（AC-52），关闭后焦点回到原来的按钮', async () => {
    const { page, writes } = await openAccounts({
      'POST /api/admin/users/2/reset-password': () => {
        // As in a browser, where the question has not given the focus back yet
        ;(document.activeElement as HTMLElement).blur()
        return { status: 200, body: { user: USERS[1], password: PASSWORD } }
      },
    })

    const reset = rowButton(page, 1, '重置密码')
    reset.element.focus()
    await click(reset)
    expect(page.text()).toContain('确定重置账号 20230001 的密码吗？')
    expect(writes()).toHaveLength(0)
    await click(button(page, '确定'))

    expect(writes().map(({ url }) => url)).toEqual(['/api/admin/users/2/reset-password'])
    expect(page.get('code').text()).toBe(PASSWORD)
    await click(button(page, '已保存，关闭'))
    await vi.waitFor(() => expect(document.activeElement).toBe(reset.element))
  })

  it('还没有回答的确认框不会被第二下点击关掉；离开页面时随之关闭，不执行', async () => {
    const { page, writes } = await openAccounts()
    // Left behind by a dialog of the test before
    document.body.className = ''
    await click(rowButton(page, 1, '重置密码'))
    // It would leave the page narrower than the window if the dialog with the password follows at once
    expect(document.body.className).not.toContain('hidden')
    const mask = page.get('.el-overlay-message-box')
    for (const event of ['mousedown', 'mouseup', 'click']) await mask.trigger(event)
    // Long enough for a box that closes to be gone
    await new Promise((resolve) => setTimeout(resolve, 100))
    expect(page.text()).toContain('确定重置账号 20230001 的密码吗？')

    await leave(page)

    expect(location.pathname).toBe('/admin/batches')
    await vi.waitFor(() => expect(page.find('.el-message-box').exists()).toBe(false))
    expect(writes()).toHaveLength(0)
  })

  it('新密码还显示着时，离开页面先询问', async () => {
    const { page } = await openAccounts({
      'POST /api/admin/users/2/reset-password': () => ({
        status: 200,
        body: { user: USERS[1], password: PASSWORD },
      }),
    })
    await click(rowButton(page, 1, '重置密码'))
    await click(button(page, '确定'))

    await leave(page)
    expect(page.text()).toContain('新密码只显示这一次，离开后不能再查看。确定离开吗？')
    await click(button(page, '取消'))

    expect(location.pathname).toBe('/admin/users')
    expect(page.get('code').text()).toBe(PASSWORD)
  })

  it('重置自己的密码后会话已失效，仍能看到新密码', async () => {
    const { page, lists } = await openAccounts({
      'POST /api/admin/users/1/reset-password': () => ({
        status: 200,
        body: { user: USERS[0], password: PASSWORD },
      }),
    })

    await click(rowButton(page, 0, '重置密码'))
    expect(page.text()).toContain('重置后须用新密码重新登录')
    await click(button(page, '确定'))

    // Any further request would be answered with 401 and lead to the login page
    expect(lists()).toHaveLength(1)
    expect(page.get('code').text()).toBe(PASSWORD)
  })
})

describe('停用账号', () => {
  it('确认后停用并刷新列表（AC-52）', async () => {
    let enabled = true
    const { page, writes } = await openAccounts(
      {
        'POST /api/admin/users/3/disable': () => {
          enabled = false
          return { status: 200, body: user(3, 't01', 'TEACHER', false) }
        },
      },
      () => [user(3, 't01', 'TEACHER', enabled)],
    )

    await click(rowButton(page, 0, '停用'))
    await click(button(page, '确定'))

    expect(writes()).toHaveLength(1)
    expect(rows(page)[0]!.text()).toContain('已停用')
  })

  it('取消确认时不停用', async () => {
    const { page, writes } = await openAccounts()

    await click(rowButton(page, 1, '停用'))
    await click(button(page, '取消'))

    expect(writes()).toHaveLength(0)
  })

  it('不能停用自己的账号，并说明原因', async () => {
    const { page } = await openAccounts()

    expect(rowButton(page, 0, '停用').element.disabled).toBe(true)
    expect(rows(page)[0]!.text()).toContain('不能停用自己的账号')
    expect(rowButton(page, 1, '停用').element.disabled).toBe(false)
  })

  it('已被其他管理员停用时（409）提示原因并刷新列表', async () => {
    let enabled = true
    const { page } = await openAccounts(
      {
        'POST /api/admin/users/3/disable': () =>
          problem(409, 'INVALID_STATE_TRANSITION', {
            title: '当前状态不允许此操作',
            detail: '账号已停用',
          }),
      },
      () => [user(3, 't01', 'TEACHER', enabled)],
    )

    await click(rowButton(page, 0, '停用'))
    enabled = false
    await click(button(page, '确定'))

    expect(page.get('[role="alert"]').text()).toContain('账号已停用')
    expect(rows(page)[0]!.text()).toContain('已停用')
  })
})
