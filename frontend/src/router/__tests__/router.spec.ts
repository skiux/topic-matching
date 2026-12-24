import { beforeEach, describe, expect, it } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { deleteCsrfCookie, fakeServer, openApp, problem } from '@/__tests__/testApp'
import { inFirstRound } from '@/views/admin/__tests__/batchData'

describe('路由守卫', () => {
  it.each(['/', '/student?page=2', '/no-such-page'])(
    '未登录时从 %s 转到登录页，记下原来的地址，不提示错误',
    async (path) => {
      const requests = fakeServer({ 'GET /api/auth/me': () => problem(401, 'UNAUTHENTICATED') })

      const page = await openApp(path)

      expect(location.pathname).toBe('/login')
      expect(new URLSearchParams(location.search).get('redirect')).toBe(path)
      expect(requests).toHaveLength(1)
      expect(page.find('[role="alert"]').exists()).toBe(false)
    },
  )

  describe.each([
    ['ADMIN', '/admin/batches'],
    ['TEACHER', '/teacher'],
    ['STUDENT', '/student'],
  ])('角色为 %s 时', (role, home) => {
    beforeEach(() => {
      fakeServer({ 'GET /api/auth/me': () => ({ status: 200, body: { username: 'user', role } }) })
    })

    it('可以打开本角色的页面', async () => {
      await openApp(`${home}?page=2`)

      expect(location.pathname + location.search).toBe(`${home}?page=2`)
    })

    it.each(['/', '/login', '/admin', '/teacher', '/student', '/no-such-page'])(
      `从 %s 进入 ${home}`,
      async (path) => {
        await openApp(path)

        expect(location.pathname).toBe(home)
      },
    )
  })
})

it.each([
  ['ADMIN', '/admin/batches/%/publications'],
  ['TEACHER', '/teacher/batches/%/publications'],
])('角色为 %s 时，在历史记录中直接跳到另一批次的同一页面，会加载该批次', async (role, path) => {
  const batch = () => ({ status: 200, body: inFirstRound('FILLING') })
  const empty = () => ({ status: 200, body: { items: [], total: 0 } })
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'user', role } }),
    'GET /api/publications': () => ({ status: 200, body: [] }),
    'GET /api/admin/batches/7': batch,
    'GET /api/admin/batches/8': batch,
    'GET /api/admin/batches/7/participants': empty,
    'GET /api/admin/batches/8/participants': empty,
  })
  await openApp(path.replace('%', '7'))

  history.pushState(null, '', path.replace('%', '8'))
  window.dispatchEvent(new PopStateEvent('popstate'))
  await flushPromises()

  expect(requests.at(-1)!.url).toContain(role === 'ADMIN' ? '8' : 'batchId=8')
})

describe('401 处理', () => {
  beforeEach(deleteCsrfCookie)

  it('会话失效后清除当前用户，转到登录页并记下原来的地址', async () => {
    let expired = false
    fakeServer({
      'GET /api/auth/me': () =>
        expired
          ? problem(401, 'UNAUTHENTICATED')
          : { status: 200, body: { username: 'student1', role: 'STUDENT' } },
      'GET /api/any': () => problem(401, 'UNAUTHENTICATED'),
    })
    const page = await openApp('/student?page=2')
    expect(page.get('header').text()).toContain('student1')

    expired = true
    const { default: http } = await import('@/api/http')
    // The second 401 arrives when the login page is already shown
    for (let i = 0; i < 2; i++) {
      await expect(http.get('/any')).rejects.toMatchObject({ status: 401 })
      await flushPromises()
    }

    expect(location.pathname).toBe('/login')
    expect(new URLSearchParams(location.search).get('redirect')).toBe('/student?page=2')
    expect(page.get('header').text()).not.toContain('student1')
  })

  it('页面的几个请求同时返回 401 时，只提示一次', async () => {
    let expired = false
    const answer = (body: unknown) => () =>
      expired ? problem(401, 'UNAUTHENTICATED') : { status: 200, body }
    fakeServer({
      'GET /api/auth/me': answer({ username: 'student1', role: 'STUDENT' }),
      'GET /api/batches': answer([]),
      'GET /api/student/admissions': answer([]),
      'GET /api/student/allocation-result': answer(null),
    })
    const page = await openApp('/student/batches/7/admissions')

    expired = true
    window.dispatchEvent(new Event('focus'))
    await flushPromises()

    expect(location.pathname).toBe('/login')
    expect(page.findAll('.el-message')).toHaveLength(1)
  })
})
