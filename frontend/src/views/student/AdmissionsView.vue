<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  confirmAdmission,
  declineAdmission,
  listStudentAdmissions,
  type StudentAdmission,
} from '@/api/studentAdmissions'
import AllocationResult from '@/components/AllocationResult.vue'
import PageSection from '@/components/PageSection.vue'
import StatusTag from '@/components/StatusTag.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { useRefresh } from '@/utils/refresh'
import { answerPeriod, sourceName } from '@/utils/selection'
import { ADMISSION_STATUSES } from '@/utils/status'
import { confirm, useSubmit } from '@/utils/submit'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()
const admissions = ref<StudentAdmission[]>()

async function load() {
  admissions.value = await listStudentAdmissions(id)
}

useRefresh(load)

/** There is never more than one (BR-04) */
const pending = computed(() => admissions.value?.find(({ status }) => status === 'PENDING'))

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
  if (!(await confirm(`确定拒绝题目“${topicTitle}”的录取吗？${consequence}`, true))) return
  await submit(async () => {
    await declineAdmission(admissionId, load)
    await load()
  })
}
</script>

<template>
  <UserBatchHeader :id="id" />
  <PageSection v-if="pending" title="待确认的录取" :class="{ pending: !pending.unavailableReason }">
    <div>
      <p class="topic">{{ pending.topicTitle }}</p>
      <p>
        指导教师：{{ pending.teacherName }}
        <span v-if="pending.teacherContact" class="hint">{{ pending.teacherContact }}</span>
      </p>
    </div>
    <el-alert
      :type="pending.unavailableReason ? 'info' : 'warning'"
      show-icon
      :closable="false"
      :title="answerPeriod(pending)"
    />
    <div v-if="!pending.unavailableReason">
      <el-button type="primary" :disabled="submitting" @click="accept(pending)">确认录取</el-button>
      <el-button type="danger" plain :disabled="submitting" @click="decline(pending)">
        拒绝
      </el-button>
    </div>
  </PageSection>
  <AllocationResult :batch-id="id" />
  <PageSection v-if="admissions" title="录取列表">
    <el-table :data="admissions" row-key="id" empty-text="暂无录取结果">
      <el-table-column label="题目" min-width="200">
        <template #default="{ row }">
          <RouterLink
            :to="{ name: 'student-topic', params: { id: row.topicId }, query: { batch: id } }"
          >
            {{ row.topicTitle }}
          </RouterLink>
        </template>
      </el-table-column>
      <el-table-column prop="teacherName" label="指导教师" width="84" />
      <el-table-column
        label="联系方式"
        min-width="170"
        :formatter="({ teacherContact }: StudentAdmission) => teacherContact ?? '—'"
      />
      <el-table-column label="来源" width="125" :formatter="sourceName" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <StatusTag :status="ADMISSION_STATUSES[(row as StudentAdmission).status]" />
        </template>
      </el-table-column>
    </el-table>
  </PageSection>
</template>

<style scoped>
/* Waits for the student */
.pending {
  border-color: var(--el-color-warning);
  border-left-width: 4px;
  /* The text stays in line with that of the other sections */
  padding-left: 21px;
}

.topic {
  font-size: 18px;
  font-weight: 600;
}
</style>
