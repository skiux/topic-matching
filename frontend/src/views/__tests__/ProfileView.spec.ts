import { describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import type { StudentProfile, TeacherProfile } from '@/api/profiles'
import { fakeServer, field, openApp, problem } from '@/__tests__/testApp'

const student: StudentProfile = {
  studentNo: '2023',
  name: '张三',
  majorName: '软件工程',
  className: '一班',
  profile: null,
}

const teacher: TeacherProfile = {
  teacherNo: 'T01',
  name: '李老师',
  title: '讲师',
  researchArea: null,
  contact: 'A101',
}

async function openProfile(
  role: 'STUDENT' | 'TEACHER',
  handlers: Parameters<typeof fakeServer>[0],
) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: '2023', role } }),
    'GET /api/student/profile': () => ({ status: 200, body: student }),
    'GET /api/teacher/profile': () => ({ status: 200, body: teacher }),
    ...handlers,
  })
  const page = await openApp(`/${role.toLowerCase()}/profile`)
  return {
    page,
    save: async () => {
      await page.get('main form').trigger('submit')
      await flushPromises()
      return JSON.parse(requests.at(-1)!.body!)
    },
  }
}

describe('个人资料', () => {
  it('学生修改简介和技能，学号、姓名、专业和班级只读', async () => {
    const { page, save } = await openProfile('STUDENT', {
      'PUT /api/student/profile': () => ({ status: 200, body: { ...student, profile: '会 Java' } }),
    })
    expect(page.get('main h2').text()).toBe('张三（2023）')
    expect(page.get('main').text()).toContain('软件工程，一班')

    await page.get('textarea').setValue(' 会 Java ')

    expect(await save()).toEqual({ profile: '会 Java' })
    expect(page.get<HTMLTextAreaElement>('textarea').element.value).toBe('会 Java')
    expect(page.get('[role="alert"]').text()).toContain('已保存')
  })

  it('教师修改职称、研究方向和联系方式，清空的内容提交为 null', async () => {
    const saved = { ...teacher, researchArea: '数据库', contact: null }
    const { page, save } = await openProfile('TEACHER', {
      'PUT /api/teacher/profile': () => ({ status: 200, body: saved }),
    })
    expect(field(page, '职称').element.value).toBe('讲师')

    await field(page, '研究方向').setValue('数据库')
    await field(page, '联系方式').setValue(' ')

    expect(await save()).toEqual({ title: '讲师', researchArea: '数据库', contact: null })
    expect(field(page, '联系方式').element.value).toBe('')
  })

  it('被服务器拒绝时，在对应的输入框旁显示原因，已填内容保留', async () => {
    const errors = [{ field: 'title', reason: '个数必须在 0 和 50 之间' }]
    const { page, save } = await openProfile('TEACHER', {
      'PUT /api/teacher/profile': () => problem(400, 'VALIDATION_FAILED', { errors }),
    })

    await field(page, '职称').setValue('教授')
    await save()

    await vi.waitFor(() => expect(page.get('main form').text()).toContain(errors[0]!.reason))
    expect(field(page, '职称').element.value).toBe('教授')
  })
})
