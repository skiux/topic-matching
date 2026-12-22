import { beforeEach, describe, expect, it } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { deleteCsrfCookie, fakeServer, openApp, problem } from '@/__tests__/testApp'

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
    const page = await openApp('/?page=2')
    expect(page.get('header').text()).toContain('student1')

    expired = true
    const { default: http } = await import('@/api/http')
    // The second 401 arrives when the login page is already shown
    for (let i = 0; i < 2; i++) {
      await expect(http.get('/any')).rejects.toMatchObject({ status: 401 })
      await flushPromises()
    }

    expect(location.pathname).toBe('/login')
    expect(new URLSearchParams(location.search).get('redirect')).toBe('/?page=2')
    expect(page.get('header').text()).not.toContain('student1')
  })
})
