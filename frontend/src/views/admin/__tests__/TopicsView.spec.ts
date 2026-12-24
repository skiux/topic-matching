import { expect, it } from 'vitest'
import { button, choose, click, fakeServer, field, openApp } from '@/__tests__/testApp'
import { started } from './batchData'

const TOPIC = {
  id: 5,
  title: '<b>图像检索</b>',
  teacherId: 1,
  teacherNo: 't01',
  teacherName: '王老师',
  capacity: 2,
  occupied: 1,
  reviewStatus: 'PENDING_REVIEW',
}

async function openTopics() {
  const requests = fakeServer({
    'GET /api/auth/me': () => ({ status: 200, body: { username: 'admin', role: 'ADMIN' } }),
    'GET /api/admin/batches/7': () => ({ status: 200, body: started() }),
    'GET /api/admin/topics': () => ({ status: 200, body: { items: [TOPIC], total: 45 } }),
  })
  const page = await openApp('/admin/batches/7/topics')
  const lists = () => requests.map(({ url }) => url).filter((url) => url.includes('/topics?'))
  return { page, lists }
}

it('题目列表显示教师、状态和占用，并链接到题目', async () => {
  const { page } = await openTopics()

  expect(page.findAll('tbody td').map((cell) => cell.text())).toEqual([
    '<b>图像检索</b>',
    '王老师（t01）',
    '待审核',
    '2',
    '1',
  ])
  expect(page.get('tbody .el-tag').attributes('title')).toBe('PENDING_REVIEW')
  expect(page.get('tbody a').attributes('href')).toBe('/admin/topics/5')
  expect(page.get('nav [aria-current="page"]').text()).toBe('题目')
})

it('题目列表按状态和关键字筛选，在服务端分页', async () => {
  const { page, lists } = await openTopics()

  await choose(page, '状态', '已撤下')
  await field(page, '名称、工号或姓名包含').setValue(' t01 ')
  await click(button(page, '查询'))
  await click(page.get('.el-pagination .btn-next'))

  const filter = 'batchId=7&status=WITHDRAWN&keyword=t01'
  expect(lists()).toEqual([
    '/api/admin/topics?batchId=7&page=1&size=20',
    `/api/admin/topics?${filter}&page=1&size=20`,
    `/api/admin/topics?${filter}&page=2&size=20`,
  ])
})
