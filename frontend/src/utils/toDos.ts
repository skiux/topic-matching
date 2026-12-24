import { listStudentAdmissions } from '@/api/studentAdmissions'
import { fetchStudentApplications } from '@/api/studentApplications'
import { listTeacherApplications } from '@/api/teacherApplications'
import { answerPeriod } from '@/utils/selection'

/** Something in a batch that waits for the user, and the page where it can be dealt with */
export interface ToDo {
  text: string
  page: string
  /** Whether the user can do something about it now */
  open: boolean
}

/** An admission to answer; without any admission, the applications that a teacher has returned */
export async function studentToDos(batchId: number): Promise<ToDo[]> {
  const [admissions, { applications }] = await Promise.all([
    listStudentAdmissions(batchId),
    fetchStudentApplications(batchId),
  ])
  const pending = admissions.find(({ status }) => status === 'PENDING')
  if (pending) {
    const text = `题目“${pending.topicTitle}”的录取待确认。${answerPeriod(pending)}`
    return [{ text, page: 'student-admissions', open: !pending.unavailableReason }]
  }
  if (admissions.some(({ status }) => status === 'EFFECTIVE')) return []
  return applications
    .filter(({ reasonCode }) => reasonCode === 'TEACHER')
    .map(({ topicTitle, reasonText }) => ({
      text: `题目“${topicTitle}”被教师退回${reasonText ? `：${reasonText}` : ''}`,
      page: 'student-applications',
      open: false,
    }))
}

/** The applications of the present processing stage */
export async function teacherToDos(batchId: number): Promise<ToDo[]> {
  const { round, applications } = await listTeacherApplications(
    { batchId, decidableOnly: true },
    1,
    1,
  )
  if (!applications.total) return []
  const text = round?.open
    ? `本段有 ${applications.total} 份申请待处理`
    : `本段已截止，有 ${applications.total} 份申请没有处理`
  return [{ text, page: 'teacher-applications', open: !!round?.open }]
}
