<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import {
  fetchStudentApplications,
  updateApplicationOrder,
  withdrawApplication,
  type StudentApplication,
  type StudentApplications,
} from '@/api/studentApplications'
import PageSection from '@/components/PageSection.vue'
import RoundSummary from '@/components/RoundSummary.vue'
import StatusTag from '@/components/StatusTag.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { useRefresh } from '@/utils/refresh'
import { REASONS } from '@/utils/selection'
import { APPLICATION_STATUSES } from '@/utils/status'
import { choosesPreferences, isAllocation } from '@/utils/studentTopic'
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

/** Whether the order of the round can be changed and its applications can be withdrawn */
function canChange(roundNo: number): boolean {
  return !!order.value.length && roundNo === data.value?.round?.roundNo
}

/** The others of the round are numbered again without those that end in the filling stage */
function hasRank({ status, reasonCode }: StudentApplication) {
  return (
    status !== 'WITHDRAWN' && reasonCode !== 'TOPIC_WITHDRAWN' && reasonCode !== 'STUDENT_EXCLUDED'
  )
}

async function move({ id: applicationId }: StudentApplication, step: -1 | 1) {
  const button = document.activeElement as HTMLButtonElement
  const ids = order.value.filter((other) => other !== applicationId)
  ids.splice(order.value.indexOf(applicationId) + step, 0, applicationId)
  order.value = ids
  await nextTick()
  // The row loses the focus when it is moved in the page; at either end only the other arrow can be used
  const other = step < 0 ? button.nextElementSibling : button.previousElementSibling
  const target = button.disabled ? (other as HTMLElement) : button
  target.focus()
}

function saveOrder() {
  return submit(async () => {
    await updateApplicationOrder(data.value!.round!.id, order.value, load)
    await load()
  })
}

async function withdraw({ id: applicationId, topicTitle }: StudentApplication) {
  const consequence = '本轮填报截止前可以重新填报，但选报名额可能已被他人占用。'
  if (!(await confirm(`确定撤回志愿“${topicTitle}”吗？${consequence}`, true))) return
  await submit(async () => {
    await withdrawApplication(applicationId, load)
    await load()
  })
}
</script>

<template>
  <UserBatchHeader :id="id" :stage="data?.round?.stage" />
  <template v-if="data">
    <RoundSummary v-if="data.round" :round="data.round">
      <el-alert
        v-if="data.round.stage === 'FILLING'"
        type="info"
        show-icon
        :closable="false"
        title="教师分段处理志愿：第 1 分段只处理每个人的第一志愿，之后依次处理后面的志愿。第一志愿落空后，后面的志愿可能已被他人的第一志愿占满。"
      />
      <el-alert
        v-if="choosesPreferences(data.round)"
        type="info"
        show-icon
        :closable="false"
        title="调剂按随机的顺序逐人处理。轮到您时，按您的志愿顺序取第一道还能分配的题目；都不能分配时，从其他可分配的题目中随机抽取一道。"
      />
    </RoundSummary>

    <PageSection v-if="!rounds.length" title="我的志愿">
      <el-alert
        v-if="!data.round"
        type="info"
        show-icon
        :closable="false"
        title="题目尚未发布，第一轮填报开始后可以填报志愿。"
      />
      <p v-else-if="data.round.unavailableReason">没有填报志愿。</p>
      <p v-else>
        还没有填报志愿。
        <RouterLink :to="{ name: 'student-topics', params: { id } }">浏览可选题目</RouterLink>
      </p>
    </PageSection>
    <PageSection v-for="{ roundNo, applications } in rounds" :key="roundNo" :title="title(roundNo)">
      <template v-if="canChange(roundNo)" #actions>
        <el-button :disabled="!unsaved || submitting" @click="order = savedOrder">
          放弃修改
        </el-button>
        <el-button type="primary" :disabled="!unsaved || submitting" @click="saveOrder">
          保存顺序
        </el-button>
      </template>
      <el-table :data="applications" row-key="id">
        <el-table-column
          label="志愿序号"
          width="90"
          :formatter="
            (application: StudentApplication) =>
              hasRank(application) ? String(application.preferenceRank) : '—'
          "
        />
        <el-table-column label="题目" min-width="190">
          <template #default="{ row }">
            <template v-if="row.reasonCode === 'TOPIC_WITHDRAWN'">{{ row.topicTitle }}</template>
            <RouterLink
              v-else
              :to="{ name: 'student-topic', params: { id: row.topicId }, query: { batch: id } }"
            >
              {{ row.topicTitle }}
            </RouterLink>
            <div v-if="row.applyReason" class="hint text">申请理由：{{ row.applyReason }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="teacherName" label="指导教师" width="84" />
        <el-table-column label="状态" min-width="150">
          <template #default="{ row }">
            <StatusTag :status="APPLICATION_STATUSES[(row as StudentApplication).status]" />
            <div v-if="row.reasonCode" class="hint">
              {{ REASONS[(row as StudentApplication).reasonCode!] }}
            </div>
            <div v-if="row.reasonText" class="text">退回理由：{{ row.reasonText }}</div>
          </template>
        </el-table-column>
        <el-table-column v-if="canChange(roundNo)" label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <template v-if="row.status === 'SUBMITTED'">
              <el-button
                link
                type="primary"
                size="small"
                :disabled="submitting || row.preferenceRank === 1"
                @click="move(row as StudentApplication, -1)"
              >
                上移
              </el-button>
              <el-button
                link
                type="primary"
                size="small"
                :disabled="submitting || row.preferenceRank === order.length"
                @click="move(row as StudentApplication, 1)"
              >
                下移
              </el-button>
              <el-button
                link
                type="danger"
                size="small"
                :disabled="submitting || unsaved"
                @click="withdraw(row as StudentApplication)"
              >
                撤回
              </el-button>
            </template>
          </template>
        </el-table-column>
      </el-table>
      <!-- Below the table, so that the buttons in its rows do not move away from the pointer -->
      <el-alert
        v-if="canChange(roundNo) && unsaved"
        type="warning"
        show-icon
        :closable="false"
        title="顺序有未保存的修改，请先保存或放弃，再撤回志愿"
      />
    </PageSection>
  </template>
</template>
