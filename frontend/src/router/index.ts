import { createRouter, createWebHistory } from 'vue-router'
import { isAxiosError } from 'axios'
import http from '@/api/http'
import { showError } from '@/api/errors'
import { useAuthStore } from '@/stores/auth'
import HomeView from '@/views/HomeView.vue'
import LoginView from '@/views/LoginView.vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/login', name: 'login', component: LoginView },
    { path: '/', component: HomeView },
  ],
})

// Applies at start-up, after logout and after a 401, so also before the login page is shown:
// the login needs the XSRF-TOKEN cookie that this request brings (ADR 0002)
router.beforeEach(async () => {
  const auth = useAuthStore()
  if (auth.user === undefined) await auth.load().catch(showError)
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
