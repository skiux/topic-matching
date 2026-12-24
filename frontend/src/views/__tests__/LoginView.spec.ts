import { beforeEach, describe, expect, it } from 'vitest'
import { flushPromises, type DOMWrapper } from '@vue/test-utils'
import {
  deleteCsrfCookie,
  fakeServer,
  openApp,
  problem,
  type FakeResponse,
} from '@/__tests__/testApp'

const unauthenticated = () => problem(401, 'UNAUTHENTICATED')
const student = () => ({ status: 200, body: { username: 'student1', role: 'STUDENT' } })

async function login(page: DOMWrapper<Element>, username = 'student1', password = 'a&b c') {
  await page.get('input[autocomplete="username"]').setValue(username)
  await page.get('input[type="password"]').setValue(password)
  await page.get('form').trigger('submit')
  await flushPromises()
}

describe('登录页', () => {
  beforeEach(deleteCsrfCookie)

  it('显示前请求一次 /me，返回 401 时不跳转也不提示错误', async () => {
    const requests = fakeServer({ 'GET /api/auth/me': unauthenticated })

    const page = await openApp('/login')

    expect(requests).toHaveLength(1)
    expect(location.pathname + location.search).toBe('/login')
    expect(page.find('form').exists()).toBe(true)
    expect(page.find('[role="alert"]').exists()).toBe(false)
  })

  it('提示只保证桌面版 Chrome 和 Edge（NFR-08，AC-76 的一部分）', async () => {
    fakeServer({ 'GET /api/auth/me': unauthenticated })

    const page = await openApp('/login')

    expect(page.text()).toContain('请使用桌面版 Chrome 或 Edge 的最近两个大版本')
  })

  it('以表单编码提交用户名和密码，成功后回到原来的地址', async () => {
    const requests = fakeServer({
      'GET /api/auth/me': unauthenticated,
      'POST /api/auth/login': student,
    })
    const page = await openApp('/login?redirect=/student?page=2')

    await login(page)

    expect(requests.map(({ url }) => url)).toEqual([
      '/api/auth/me',
      '/api/auth/login',
      '/api/batches',
    ])
    expect(requests[1]?.headers['Content-Type']).toContain('application/x-www-form-urlencoded')
    expect(requests[1]?.body).toBe('username=student1&password=a%26b+c')
    expect(location.pathname + location.search).toBe('/student?page=2')
    expect(page.get('header').text()).toContain('student1（学生）')
  })

  it.each([
    ['其他角色的页面', '/admin'],
    ['不存在的页面', '/no-such-page'],
    ['其他网站', 'https://evil.example/student'],
    ['省略协议的其他网站', '//evil.example/student'],
  ])('redirect 是%s时，登录后进入本角色首页', async (_, redirect) => {
    fakeServer({ 'GET /api/auth/me': unauthenticated, 'POST /api/auth/login': student })
    const page = await openApp(`/login?redirect=${encodeURIComponent(redirect)}`)

    await login(page)

    expect(location.pathname).toBe('/student')
  })

  it('请求返回前登录按钮不可用；用户名或密码错误时留在登录页并提示', async () => {
    let respond!: (response: FakeResponse) => void
    fakeServer({
      'GET /api/auth/me': unauthenticated,
      'POST /api/auth/login': () => new Promise((resolve) => (respond = resolve)),
    })
    const page = await openApp('/login')
    const button = page.get<HTMLButtonElement>('button[type="submit"]').element

    await login(page)
    expect(button.disabled).toBe(true)

    respond(unauthenticated())
    await flushPromises()
    expect(button.disabled).toBe(false)
    expect(location.pathname).toBe('/login')
    expect(page.get('form').text()).toContain('用户名或密码错误')
  })

  it('登录请求出错时提示原因，不重复发送，按钮恢复可用', async () => {
    const requests = fakeServer({
      'GET /api/auth/me': unauthenticated,
      'POST /api/auth/login': () => problem(500, 'INTERNAL_ERROR'),
    })
    const page = await openApp('/login')

    await login(page)

    expect(page.text()).toContain('操作失败，请稍后重试（追踪号：trace-1）')
    expect(page.text()).not.toContain('用户名或密码错误')
    expect(requests.map(({ url }) => url)).toEqual(['/api/auth/me', '/api/auth/login'])
    expect(page.get<HTMLButtonElement>('button[type="submit"]').element.disabled).toBe(false)
  })

  it('AC-47 账号在本机 IP 上被锁定时，提示稍后重试', async () => {
    fakeServer({
      'GET /api/auth/me': unauthenticated,
      'POST /api/auth/login': () =>
        problem(429, 'LOGIN_LOCKED', { detail: '连续登录失败次数过多，请在 15 分钟后重试' }),
    })
    const page = await openApp('/login')

    await login(page)

    expect(page.text()).toContain('连续登录失败次数过多，请在 15 分钟后重试')
    expect(page.text()).not.toContain('用户名或密码错误')
  })

  it('没有填写完整时提示，不发送登录请求', async () => {
    const requests = fakeServer({ 'GET /api/auth/me': unauthenticated })
    const page = await openApp('/login')

    await login(page, 'student1', '')

    expect(requests).toHaveLength(1)
    expect(page.get('form').text()).toContain('请输入用户名和密码')
  })

  it('缺少 CSRF 令牌（403）时重新请求 /me，再登录一次', async () => {
    const requests = fakeServer({
      'GET /api/auth/me': unauthenticated,
      'POST /api/auth/login': student,
    })
    const page = await openApp('/login')
    deleteCsrfCookie()

    await login(page)

    expect(requests.map(({ url }) => url)).toEqual([
      '/api/auth/me',
      '/api/auth/login',
      '/api/auth/me',
      '/api/auth/login',
      '/api/batches',
    ])
    expect(location.pathname).toBe('/student')
  })

  it('连不上服务器时提示原因并显示登录页，恢复后可以登录', async () => {
    let online = false
    fakeServer({
      'GET /api/auth/me': () => (online ? unauthenticated() : undefined),
      'POST /api/auth/login': student,
    })
    const page = await openApp('/login')
    expect(page.text()).toContain('无法连接服务器，请检查网络后重试')

    online = true
    await login(page)

    expect(location.pathname).toBe('/student')
  })
})
