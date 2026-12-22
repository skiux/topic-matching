import { createRouter, createWebHistory } from 'vue-router'
import { isAxiosError } from 'axios'
import type { Role } from '@/api/auth'
import http from '@/api/http'
import { showError } from '@/api/errors'
import { useAuthStore } from '@/stores/auth'
import HomeView from '@/views/HomeView.vue'
import LoginView from '@/views/LoginView.vue'

declare module 'vue-router' {
  interface RouteMeta {
    /** The only role that can open the page */
    role?: Role
  }
}

const HOMES: Record<Role, string> = { ADMIN: '/admin', TEACHER: '/teacher', STUDENT: '/student' }

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/login', name: 'login', component: LoginView },
    { path: HOMES.ADMIN, component: HomeView, meta: { role: 'ADMIN' } },
    { path: HOMES.TEACHER, component: HomeView, meta: { role: 'TEACHER' } },
    { path: HOMES.STUDENT, component: HomeView, meta: { role: 'STUDENT' } },
    // "/" and unknown paths. Never shown: without a role, the guard leads to the user's home page.
    { path: '/:path(.*)*', component: HomeView },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  // Applies at start-up, after logout and after a 401, so also before the login page is shown:
  // the login needs the XSRF-TOKEN cookie that this request brings (ADR 0002)
  if (auth.user === undefined) await auth.load().catch(showError)

  if (!auth.user) {
    return to.name === 'login' || { name: 'login', query: { redirect: to.fullPath } }
  }
  return to.meta.role === auth.user.role || HOMES[auth.user.role]
})

// GET /auth/me and the login accept 401 as an answer; for other requests the session has expired
http.interceptors.response.use(undefined, (error: unknown) => {
  if (isAxiosError(error) && error.response?.status === 401) {
    useAuthStore().clear()
    const { name, fullPath } = router.currentRoute.value
    if (name !== 'login') router.replace({ name: 'login', query: { redirect: fullPath } })
  }
  return Promise.reject(error)
})

export default router
