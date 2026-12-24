<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  fetchStudentApplications,
  updateApplicationOrder,
  withdrawApplication,
  type StudentApplication,
  type StudentApplications,
} from '@/api/studentApplications'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { useRefresh } from '@/utils/refresh'
import { applicationStatus } from '@/utils/selection'
import { choosesPreferences, countText, isAllocation, roundReason } from '@/utils/studentTopic'
import { confirm, useSubmit } from '@/utils/submit'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()
const data = ref<StudentApplications>()

/** The ids of the applications that can be ordered and withdrawn, in the saved order */
const savedOrder = computed(() => {
  const { round, applications = [] } = data.value ?? {}
  if (!round || round.unavailableReason === 'STAGE_CLOSED') return []
  return applications
    .filter(({ roundNo, status }) => roundNo === round.roundNo && status === 'SUBMITTED')
    .map((application) => application.id)
})
/** The same ids in the order on the page */
const order = ref<number[]>([])
const unsaved = computed(() => order.value.join() !== savedOrder.value.join())

async function load() {
  const loaded = await fetchStudentApplications(id)
  // Changed on this page, as opposed to an order that has been saved elsewhere meanwhile
  const edited = unsaved.value
  data.value = loaded
  // An unsaved order survives as long as it is about the same applications
  const same =
    order.value.length === savedOrder.value.length &&
    order.value.every((other) => savedOrder.value.includes(other))
  if (!edited || !same) order.value = savedOrder.value
}

useRefresh(load)

/** The latest round first, and in it the applications that can be ordered */
const rounds = computed(() => {
  const all = data.value?.applications ?? []
  const ordered = order.value.map((applicationId, i) => ({
    ...all.find((application) => application.id === applicationId)!,
    preferenceRank: i + 1,
  }))
  const rows = [...ordered, ...all.filter((application) => !order.value.includes(application.id))]
  return [...new Set(rows.map(({ roundNo }) => roundNo))].map((roundNo) => ({
    roundNo,
    applications: rows.filter((application) => application.roundNo === roundNo),
  }))
})

/** The heading of a round; only the present one can be the allocation round, which is the last */
function title(roundNo: number): string {
  const round = data.value?.round
  return round?.roundNo === roundNo && isAllocation(round) ? '调剂志愿' : `第 ${roundNo} 轮`
}

/** The others of the round are numbered again without those that end in the filling stage */
function hasRank({ status, reasonCode }: StudentApplication) {
  return (
    status !== 'WITHDRAWN' && reasonCode !== 'TOPIC_WITHDRAWN' && reasonCode !== 'STUDENT_EXCLUDED'
  )
}

function move({ id: applicationId }: StudentApplication, step: -1 | 1) {
  const ids = order.value.filter((other) => other !== applicationId)
  ids.splice(order.value.indexOf(applicationId) + step, 0, applicationId)
  order.value = ids
}

function saveOrder() {
  return submit(async () => {
    await updateApplicationOrder(data.value!.round!.id, order.value, load)
    await load()
  })
}

async function withdraw({ id: applicationId, topicTitle }: StudentApplication) {
  const consequence = '本轮填报截止前可以重新填报，但选报名额可能已被他人占用。'
  if (!(await confirm(`确定撤回志愿“${topicTitle}”吗？${consequence}`))) return
  await submit(async () => {
    await withdrawApplication(applicationId, load)
    await load()
  })
}
</script>

<template>
  <UserBatchHeader :id="id" :stage="data?.round?.stage" />
  <h1>我的志愿</h1>
  <template v-if="data">
    <template v-if="data.round">
      <p>{{ countText(data.round) }}</p>
      <p v-if="data.round.unavailableReason">{{ roundReason(data.round) }}</p>
      <p v-if="data.round.stage === 'FILLING'">
        教师分段处理志愿：第 1
        分段只处理每个人的第一志愿，之后依次处理后面的志愿。第一志愿落空后，后面的志愿可能已被他人的第一志愿占满。
      </p>
      <p v-if="choosesPreferences(data.round)">
        调剂按随机的顺序逐人处理。轮到您时，按您的志愿顺序取第一道还能分配的题目；都不能分配时，从其他可分配的题目中随机抽取一道。
      </p>
    </template>
    <p v-if="!rounds.length && data.round?.unavailableReason">没有填报志愿。</p>
    <p v-else-if="!rounds.length">
      还没有填报志愿。
      <RouterLink :to="{ name: 'student-topics', params: { id } }">浏览可选题目</RouterLink>
    </p>
    <p v-if="order.length">
      <el-button type="primary" :disabled="!unsaved || submitting" @click="saveOrder">
        保存顺序
      </el-button>
      <el-button :disabled="!unsaved || submitting" @click="order = savedOrder">放弃修改</el-button>
      <span v-if="unsaved" class="hint">顺序有未保存的修改，请先保存或放弃，再撤回志愿</span>
    </p>

    <section v-for="{ roundNo, applications } in rounds" :key="roundNo">
      <h2>{{ title(roundNo) }}</h2>
      <el-table :data="applications" row-key="id">
        <el-table-column
          label="志愿序号"
          width="90"
          :formatter="
            (application: StudentApplication) =>
              hasRank(application) ? String(application.preferenceRank) : '—'
          "
        />
        <el-table-column label="题目">
          <template #default="{ row }">
            <template v-if="row.reasonCode === 'TOPIC_WITHDRAWN'">{{ row.topicTitle }}</template>
            <RouterLink
              v-else
              :to="{ name: 'student-topic', params: { id: row.topicId }, query: { batch: id } }"
            >
              {{ row.topicTitle }}
            </RouterLink>
          </template>
        </el-table-column>
        <el-table-column prop="teacherName" label="指导教师" width="120" />
        <el-table-column label="状态">
          <template #default="{ row }">
            {{ applicationStatus(row as StudentApplication) }}
            <div v-if="row.reasonText" class="text">退回理由：{{ row.reasonText }}</div>
          </template>
        </el-table-column>
        <el-table-column label="申请理由">
          <template #default="{ row }">
            <span class="text">{{ row.applyReason ?? '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column
          v-if="order.length && roundNo === data.round?.roundNo"
          label="操作"
          width="220"
        >
          <template #default="{ row }">
            <template v-if="row.status === 'SUBMITTED'">
              <el-button
                size="small"
                :disabled="submitting || row.preferenceRank === 1"
                @click="move(row as StudentApplication, -1)"
              >
                上移
              </el-button>
              <el-button
                size="small"
                :disabled="submitting || row.preferenceRank === order.length"
                @click="move(row as StudentApplication, 1)"
              >
                下移
              </el-button>
              <el-button
                size="small"
                type="danger"
                :disabled="submitting || unsaved"
                @click="withdraw(row as StudentApplication)"
              >
                撤回
              </el-button>
            </template>
          </template>
        </el-table-column>
      </el-table>
    </section>
  </template>
</template>

<style scoped>
h2 {
  margin: 32px 0 16px;
  font-size: 16px;
}

.text {
  white-space: pre-wrap;
}

.hint {
  margin-left: 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
