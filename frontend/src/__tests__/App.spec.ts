import { beforeEach, describe, expect, it } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import {
  csrfCookie,
  deleteCsrfCookie,
  fakeServer,
  openApp,
  problem,
  type FakeResponse,
} from './testApp'

const admin = () => ({ status: 200, body: { username: 'admin', role: 'ADMIN', name: null } })

describe('页头', () => {
  beforeEach(deleteCsrfCookie)

  it('未登录时只显示系统名称', async () => {
    fakeServer({ 'GET /api/auth/me': () => problem(401, 'UNAUTHENTICATED') })

    const page = await openApp('/login')

    expect(page.get('header').text()).toBe('选题双选与调剂系统')
  })

  it('显示教师或学生的姓名和角色', async () => {
    const user = { username: '20230001', role: 'STUDENT', name: '赵一鸣' }
    fakeServer({ 'GET /api/auth/me': () => ({ status: 200, body: user }) })

    const page = await openApp('/')

    expect(page.get('header').text()).toContain('赵一鸣（学生）')
    expect(page.get('header').text()).not.toContain('20230001')
  })

  it('教师和学生的主导航标出当前的部分', async () => {
    fakeServer({
      'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role: 'STUDENT' } }),
      'GET /api/publications': () => ({ status: 200, body: [] }),
      'GET /api/student/profile': () => ({ status: 200, body: {} }),
    })
    const present = async (path: string) =>
      (await openApp(path)).findAll('.app-header nav [aria-current]').map((link) => link.text())

    expect(await present('/')).toEqual(['批次'])
    expect(await present('/student/batches/7/publications')).toEqual(['批次'])
    expect(await present('/student/profile')).toEqual(['个人资料'])
  })

  it('退出后转到登录页，并请求 /me 以取得新的 CSRF 令牌', async () => {
    let loggedOut = false
    const requests = fakeServer({
      'GET /api/auth/me': () => (loggedOut ? problem(401, 'UNAUTHENTICATED') : admin()),
      'POST /api/auth/logout': () => {
        loggedOut = true
        deleteCsrfCookie()
        return { status: 204 }
      },
    })
    const page = await openApp('/admin')
    expect(page.get('header').text()).toContain('admin（管理员）')

    await page.get('header button').trigger('click')
    await flushPromises()

    expect(requests.map(({ url }) => url)).toEqual([
      '/api/auth/me',
      '/api/batches',
      '/api/auth/logout',
      '/api/auth/me',
    ])
    expect(csrfCookie()).toBeDefined()
    expect(location.pathname).toBe('/login')
    expect(page.get('header').text()).toBe('选题双选与调剂系统')
  })

  it.each(['前', '后'])('在退出完成之%s失败的其他请求，不提示登录已失效', async (moment) => {
    let loggedOut = false
    let finish = () => {}
    let respond = (_response: FakeResponse) => {}
    let batches: () => FakeResponse | Promise<FakeResponse> = () => ({ status: 200, body: [] })
    fakeServer({
      'GET /api/auth/me': () =>
        loggedOut
          ? problem(401, 'UNAUTHENTICATED')
          : { status: 200, body: { username: '2023', role: 'STUDENT' } },
      'GET /api/batches': () => batches(),
      'POST /api/auth/logout': () => {
        loggedOut = true
        return new Promise((resolve) => (finish = () => resolve({ status: 204 })))
      },
    })
    const page = await openApp('/student')
    batches = () => new Promise((resolve) => (respond = resolve))
    window.dispatchEvent(new Event('focus'))

    await page.get('header button').trigger('click')
    await flushPromises()
    const steps = [finish, () => respond(problem(401, 'UNAUTHENTICATED'))]
    for (const step of moment === '前' ? steps.reverse() : steps) {
      step()
      await flushPromises()
    }

    expect(location.pathname).toBe('/login')
    expect(location.search).toBe('')
    expect(page.find('.el-message').exists()).toBe(false)
  })

  it('CSRF 令牌失效时换新令牌再退出一次，返回前按钮不可用', async () => {
    let respond = (_response: FakeResponse) => {}
    const requests = fakeServer({
      'GET /api/auth/me': admin,
      'POST /api/auth/logout': () => new Promise((resolve) => (respond = resolve)),
    })
    const page = await openApp('/admin')
    deleteCsrfCookie()

    await page.get('header button').trigger('click')
    await flushPromises()

    expect(page.get<HTMLButtonElement>('header button').element.disabled).toBe(true)
    respond({ status: 204 })
    await flushPromises()
    expect(requests.map(({ url }) => url)).toEqual([
      '/api/auth/me',
      '/api/batches',
      '/api/auth/logout',
      '/api/auth/me',
      '/api/auth/logout',
      '/api/auth/me',
    ])
  })

  it('退出失败时提示原因，仍是登录状态', async () => {
    fakeServer({
      'GET /api/auth/me': admin,
      'POST /api/auth/logout': () => problem(500, 'INTERNAL_ERROR'),
    })
    const page = await openApp('/admin')

    await page.get('header button').trigger('click')
    await flushPromises()

    expect(page.text()).toContain('操作失败，请稍后重试（追踪号：trace-1）')
    expect(location.pathname).toBe('/admin/batches')
    expect(page.get('header').text()).toContain('admin（管理员）')
  })
})
