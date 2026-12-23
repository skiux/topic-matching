<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  confirmAdmission,
  declineAdmission,
  listStudentAdmissions,
  type StudentAdmission,
} from '@/api/studentAdmissions'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { useRefresh } from '@/utils/refresh'
import { ADMISSION_STATUS_NAMES, sourceName } from '@/utils/selection'
import { confirm, useSubmit } from '@/utils/submit'
import { formatTime } from '@/utils/time'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()
const admissions = ref<StudentAdmission[]>()

async function load() {
  admissions.value = await listStudentAdmissions(id)
}

useRefresh(load)

/** There is never more than one (BR-04) */
const pending = computed(() => admissions.value?.find(({ status }) => status === 'PENDING'))

/** Until when a pending admission can be answered, or why it cannot; it always has both times */
function answerPeriod({ unavailableReason, confirmStartAt, confirmEndAt }: StudentAdmission) {
  const end = formatTime(confirmEndAt!)
  switch (unavailableReason) {
    case null:
      return `请在 ${end}（北京时间）前确认，逾期未确认的录取会被取消`
    case 'STAGE_CLOSED':
      return `确认阶段开始后才能确认，计划 ${formatTime(confirmStartAt!)} 至 ${end}（北京时间）`
    default:
      return '确认时间已过，等待管理员结算'
  }
}

async function accept({ id: admissionId, topicTitle }: StudentAdmission) {
  const consequence = '确认后录取生效，不能再拒绝。'
  if (!(await confirm(`确定接受题目“${topicTitle}”的录取吗？${consequence}`))) return
  await submit(async () => {
    await confirmAdmission(admissionId, load)
    await load()
  })
}

async function decline({ id: admissionId, topicTitle }: StudentAdmission) {
  const consequence = '拒绝后名额会被释放，本批次内不能再选这道题目，您将参加下一轮双选或调剂。'
  if (!(await confirm(`确定拒绝题目“${topicTitle}”的录取吗？${consequence}`))) return
  await submit(async () => {
    await declineAdmission(admissionId, load)
    await load()
  })
}
</script>

<template>
  <UserBatchHeader :id="id" />
  <h1>录取结果</h1>
  <template v-if="admissions">
    <section v-if="pending" class="pending">
      <h2>待确认的录取：{{ pending.topicTitle }}（{{ pending.teacherName }}）</h2>
      <p>{{ answerPeriod(pending) }}</p>
      <template v-if="!pending.unavailableReason">
        <el-button type="primary" :disabled="submitting" @click="accept(pending)">
          确认录取
        </el-button>
        <el-button type="danger" :disabled="submitting" @click="decline(pending)">拒绝</el-button>
      </template>
    </section>

    <el-table :data="admissions" row-key="id" empty-text="暂无录取结果">
      <el-table-column label="题目">
        <template #default="{ row }">
          <RouterLink
            :to="{ name: 'student-topic', params: { id: row.topicId }, query: { batch: id } }"
          >
            {{ row.topicTitle }}
          </RouterLink>
        </template>
      </el-table-column>
      <el-table-column prop="teacherName" label="指导教师" width="120" />
      <el-table-column
        label="联系方式"
        :formatter="({ teacherContact }: StudentAdmission) => teacherContact ?? '—'"
      />
      <el-table-column label="来源" width="140" :formatter="sourceName" />
      <el-table-column
        label="状态"
        width="100"
        :formatter="({ status }: StudentAdmission) => ADMISSION_STATUS_NAMES[status]"
      />
    </el-table>
  </template>
</template>

<style scoped>
.pending {
  margin-bottom: 24px;
  padding: 16px;
  border: 1px solid var(--el-color-warning);
  border-radius: var(--el-border-radius-base);
  background: var(--el-color-warning-light-9);
}

h2 {
  margin: 0;
  font-size: 16px;
}
</style>
