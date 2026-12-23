import { describe, expect, it } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import type { TeacherAdmission } from '@/api/teacherApplications'
import { fakeServer, openApp } from '@/__tests__/testApp'

const admission = (id: number, fields: Partial<TeacherAdmission> = {}): TeacherAdmission => ({
  id,
  topicId: 5,
  topicTitle: '选题系统',
  studentNo: `202300${id}`,
  studentName: `学生${id}`,
  majorName: '软件工程',
  className: '软工 1 班',
  source: 'DUAL_SELECTION',
  roundNo: 1,
  status: 'PENDING',
  createdAt: '2027-03-05T04:00:00Z',
  ...fields,
})

async function openPage(get: () => TeacherAdmission[]) {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 't01', role: 'TEACHER' } }),
    'GET /api/teacher/admissions': () => ({ status: 200, body: get() }),
  })
  const page = await openApp('/teacher/batches/7/admissions')
  const table = () =>
    page.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text()))
  return { page, requests, table }
}

describe('教师的录取结果', () => {
  it('显示录取到本人题目的学生、来源和状态，窗口重新获得焦点时刷新', async () => {
    let status: TeacherAdmission['status'] = 'PENDING'
    const { requests, table } = await openPage(() => [
      admission(1, { status }),
      admission(2, { source: 'ALLOCATION_RANDOM', roundNo: 3, status: 'EFFECTIVE' }),
      admission(3, { source: 'MANUAL', roundNo: null, status: 'EFFECTIVE' }),
    ])

    const student = ['选题系统', '2023001', '学生1', '软件工程', '软工 1 班']
    expect(requests.map(({ url }) => url)).toContain('/api/teacher/admissions?batchId=7')
    expect(table()[0]).toEqual([...student, '第 1 轮双选', '待确认'])
    expect(table().map((cells) => cells[5])).toEqual(['第 1 轮双选', '调剂', '人工'])

    status = 'EFFECTIVE'
    window.dispatchEvent(new Event('focus'))
    await flushPromises()

    expect(table()[0]).toEqual([...student, '第 1 轮双选', '已生效'])
  })

  it('没有录取时说明', async () => {
    const { page } = await openPage(() => [])

    expect(page.get('main').text()).toContain('暂无录取的学生')
  })
})
