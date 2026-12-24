import { createRouter, createWebHistory, type RouteLocationNormalized } from 'vue-router'
import { isAxiosError } from 'axios'
import type { Role } from '@/api/auth'
import http from '@/api/http'
import { ignoreError, showError } from '@/api/errors'
import { useAuthStore } from '@/stores/auth'
import { mayLeave } from '@/utils/leave'
import { TOPIC_STATUSES } from '@/utils/status'
import { cancelQuestion } from '@/utils/submit'
import HomeView from '@/views/HomeView.vue'
import LoginView from '@/views/LoginView.vue'
import PublicationsView from '@/views/PublicationsView.vue'
import UserLayout from '@/views/UserLayout.vue'
import AccountsView from '@/views/admin/AccountsView.vue'
import AdminLayout from '@/views/admin/AdminLayout.vue'
import AllocationView from '@/views/admin/AllocationView.vue'
import BatchCreateView from '@/views/admin/BatchCreateView.vue'
import BatchListView from '@/views/admin/BatchListView.vue'
import BatchView from '@/views/admin/BatchView.vue'
import FallbackView from '@/views/admin/FallbackView.vue'
import ImportsView from '@/views/admin/ImportsView.vue'
import LogsView from '@/views/admin/LogsView.vue'
import ParticipantsView from '@/views/admin/ParticipantsView.vue'
import AdminPublicationsView from '@/views/admin/PublicationsView.vue'
import QuotasView from '@/views/admin/QuotasView.vue'
import StatisticsView from '@/views/admin/StatisticsView.vue'
import AdminTopicsView from '@/views/admin/TopicsView.vue'
import AdminTopicView from '@/views/admin/TopicView.vue'
import StudentAdmissionsView from '@/views/student/AdmissionsView.vue'
import StudentApplicationsView from '@/views/student/ApplicationsView.vue'
import StudentProfileView from '@/views/student/ProfileView.vue'
import TopicListView from '@/views/student/TopicListView.vue'
import TopicView from '@/views/student/TopicView.vue'
import TeacherAdmissionsView from '@/views/teacher/AdmissionsView.vue'
import TeacherApplicationsView from '@/views/teacher/ApplicationsView.vue'
import TeacherProfileView from '@/views/teacher/ProfileView.vue'
import TopicsView from '@/views/teacher/TopicsView.vue'

declare module 'vue-router' {
  interface RouteMeta {
    /** The only role that can open the page */
    role?: Role
    /** The title in the menu of the administrators; other pages belong to the entry whose path they extend */
    menu?: string
    /** The path of the entry that a page belongs to if its own path does not extend it */
    menuPath?: string
    /** The name of the page of a batch that a page belongs to, see PageNav */
    tab?: string
  }
}

const HOMES: Record<Role, string> = { ADMIN: '/admin', TEACHER: '/teacher', STUDENT: '/student' }

const numericId = ({ params }: RouteLocationNormalized) => ({ id: Number(params.id) })

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/login', name: 'login', component: LoginView },
    {
      path: HOMES.ADMIN,
      component: AdminLayout,
      redirect: '/admin/batches',
      meta: { role: 'ADMIN' },
      children: [
        { path: '/admin/batches', component: BatchListView, meta: { menu: '批次' } },
        { path: '/admin/batches/new', name: 'batch-new', component: BatchCreateView },
        {
          path: '/admin/batches/:id(\\d+)',
          name: 'batch',
          component: BatchView,
          props: numericId,
        },
        {
          path: '/admin/batches/:id(\\d+)/participants',
          name: 'batch-participants',
          component: ParticipantsView,
          props: numericId,
        },
        {
          path: '/admin/batches/:id(\\d+)/quotas',
          name: 'batch-quotas',
          component: QuotasView,
          props: numericId,
        },
        {
          path: '/admin/batches/:id(\\d+)/topics',
          name: 'batch-topics',
          component: AdminTopicsView,
          props: ({ params, query }) => ({
            id: Number(params.id),
            status: String(query.status) in TOPIC_STATUSES ? query.status : undefined,
            keyword: String(query.keyword ?? ''),
            page: Number(query.page) || 1,
          }),
        },
        {
          path: '/admin/batches/:id(\\d+)/statistics',
          name: 'batch-statistics',
          component: StatisticsView,
          props: numericId,
        },
        {
          path: '/admin/batches/:id(\\d+)/allocation',
          name: 'batch-allocation',
          component: AllocationView,
          props: numericId,
        },
        {
          path: '/admin/batches/:id(\\d+)/fallback',
          name: 'batch-fallback',
          component: FallbackView,
          props: numericId,
        },
        {
          path: '/admin/batches/:id(\\d+)/publications',
          name: 'batch-publications',
          component: AdminPublicationsView,
          props: numericId,
        },
        {
          path: '/admin/batches/:id(\\d+)/logs',
          name: 'batch-logs',
          component: LogsView,
          props: ({ params, query }) => ({
            id: Number(params.id),
            studentNo: String(query.studentNo ?? ''),
            topicId: Number(query.topicId) || undefined,
            page: Number(query.page) || 1,
          }),
        },
        {
          path: '/admin/topics/:id(\\d+)',
          name: 'topic',
          component: AdminTopicView,
          props: numericId,
          meta: { menuPath: '/admin/batches', tab: 'batch-topics' },
        },
        { path: '/admin/imports', component: ImportsView, meta: { menu: '人员导入' } },
        { path: '/admin/users', component: AccountsView, meta: { menu: '账号' } },
      ],
    },
    {
      path: HOMES.TEACHER,
      component: UserLayout,
      meta: { role: 'TEACHER' },
      children: [
        { path: '', component: HomeView },
        { path: 'profile', name: 'teacher-profile', component: TeacherProfileView },
        {
          path: 'batches/:id(\\d+)/topics',
          name: 'teacher-topics',
          component: TopicsView,
          props: numericId,
        },
        {
          path: 'batches/:id(\\d+)/applications',
          name: 'teacher-applications',
          component: TeacherApplicationsView,
          props: numericId,
        },
        {
          path: 'batches/:id(\\d+)/admissions',
          name: 'teacher-admissions',
          component: TeacherAdmissionsView,
          props: numericId,
        },
        {
          path: 'batches/:id(\\d+)/publications',
          name: 'teacher-publications',
          component: PublicationsView,
          props: numericId,
        },
      ],
    },
    {
      path: HOMES.STUDENT,
      component: UserLayout,
      meta: { role: 'STUDENT' },
      children: [
        { path: '', component: HomeView },
        { path: 'profile', name: 'student-profile', component: StudentProfileView },
        {
          path: 'batches/:id(\\d+)/topics',
          name: 'student-topics',
          component: TopicListView,
          props: ({ params, query }) => ({
            id: Number(params.id),
            keyword: String(query.keyword ?? ''),
            availableOnly: query.availableOnly === 'true',
            page: Number(query.page) || 1,
          }),
        },
        {
          path: 'topics/:id(\\d+)',
          name: 'student-topic',
          component: TopicView,
          props: numericId,
        },
        {
          path: 'batches/:id(\\d+)/applications',
          name: 'student-applications',
          component: StudentApplicationsView,
          props: numericId,
        },
        {
          path: 'batches/:id(\\d+)/admissions',
          name: 'student-admissions',
          component: StudentAdmissionsView,
          props: numericId,
        },
        {
          path: 'batches/:id(\\d+)/publications',
          name: 'student-publications',
          component: PublicationsView,
          props: numericId,
        },
      ],
    },
    // "/" and unknown paths. Never shown: without a role, the guard leads to the user's home page.
    { path: '/:path(.*)*', component: HomeView },
  ],
})

router.beforeEach(async (to, from) => {
  cancelQuestion()
  const auth = useAuthStore()
  // Applies at start-up, after logout and after a 401, so also before the login page is shown:
  // the login needs the XSRF-TOKEN cookie that this request brings (ADR 0002)
  if (auth.user === undefined) await auth.load().catch(showError)

  if (auth.user ? to.meta.role !== auth.user.role : to.name !== 'login') {
    // Comes back here
    return auth.user ? HOMES[auth.user.role] : { name: 'login', query: { redirect: to.fullPath } }
  }
  // The logout has asked already
  return to.path === from.path || auth.loggingOut || mayLeave()
})

/** Set while the end of the session leads to the login page */
let toLogin: Promise<unknown> | undefined

// GET /auth/me and the login accept 401 as an answer; for other requests the session has expired
http.interceptors.response.use(undefined, (error: unknown) => {
  if (isAxiosError(error) && error.response?.status === 401) {
    const auth = useAuthStore()
    const { name, fullPath } = router.currentRoute.value
    if (toLogin || auth.loggingOut || name === 'login') {
      // Several requests can be under way when the session ends or the user logs out
      ignoreError(error)
    } else {
      auth.clear()
      toLogin = router
        .replace({ name: 'login', query: { redirect: fullPath } })
        .finally(() => (toLogin = undefined))
    }
  }
  return Promise.reject(error)
})

export default router
