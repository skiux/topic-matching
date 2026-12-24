<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  admitApplication,
  listTeacherApplications,
  type TeacherApplication,
  type TeacherApplications,
} from '@/api/teacherApplications'
import PageSection from '@/components/PageSection.vue'
import ReturnDialog from '@/components/ReturnDialog.vue'
import StatList from '@/components/StatList.vue'
import StatusTag from '@/components/StatusTag.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { PAGE_SIZE } from '@/utils/pages'
import { useRefresh } from '@/utils/refresh'
import { REASONS } from '@/utils/selection'
import { APPLICATION_STATUSES } from '@/utils/status'
import { confirm, useSubmit } from '@/utils/submit'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()
const data = ref<TeacherApplications>()
const topicId = ref<number>()
const decidableOnly = ref(true)
const page = ref(1)
/** The application for which the dialog is open */
const returning = ref<TeacherApplication>()

let latest = 0
async function load(): Promise<void> {
  const request = ++latest
  const filter = { batchId: id, topicId: topicId.value, decidableOnly: decidableOnly.value }
  const loaded = await listTeacherApplications(filter, page.value, PAGE_SIZE)
  // A slow answer for earlier filters must not replace that for the present ones
  if (request !== latest) return
  // Outside the processing stages, the page opens with all applications
  if (!data.value && decidableOnly.value && !loaded.round?.processedRank) {
    decidableOnly.value = false
    return load()
  }
  data.value = loaded
}

useRefresh(load)

/** Changed filters lead to the first page */
function search() {
  page.value = 1
  return load()
}

const figures = computed(() => {
  if (!data.value) return []
  const { quota, quotaOccupied } = data.value
  return [
    { label: '名额', value: quota },
    { label: '已占用', value: quotaOccupied },
    { label: '余量', value: quota - quotaOccupied },
  ]
})

/** What can be done at present, for the notice above the applications */
const period = computed(() => {
  const round = data.value?.round
  if (!round) return { type: 'info', title: '第一轮填报开始后可以查看申请' } as const
  if (!round.processedRank) {
    return { type: 'info', title: '申请只能在处理分段中录取或退回，现在只能查看' } as const
  }
  return round.open
    ? ({
        type: 'info',
        title: `本段处理志愿序号为 ${round.processedRank} 的申请，结束时仍未处理的由系统退回`,
      } as const)
    : ({ type: 'warning', title: '本段已截止，等待管理员推进，不能再录取或退回' } as const)
})

/** Whether applications can be admitted or returned at present */
const decisionsOpen = computed(() => !!data.value?.round?.processedRank && data.value.round.open)

/** Why the student cannot be admitted; undefined if there is a place left */
function fullReason({ placeError }: TeacherApplication): string | undefined {
  switch (placeError) {
    case null:
      return undefined
    case 'TOPIC_QUOTA_EXHAUSTED':
      return '题目已录满'
    case 'MAJOR_QUOTA_EXHAUSTED':
      return '该专业在本题的配额已满'
    default:
      return '名额已用完'
  }
}

/** For example 教师退回：方向不符 */
function returnReason({ reasonCode, reasonText }: TeacherApplication): string {
  return [reasonCode && REASONS[reasonCode], reasonText].filter(Boolean).join('：')
}

async function admit(application: TeacherApplication) {
  const { studentNo, studentName, topicTitle } = application
  const question = `确定录取 ${studentNo} ${studentName} 到题目“${topicTitle}”吗？`
  const consequence = '录取后您不能撤销，只有管理员可以解除；该学生本轮的其他志愿会同时关闭。'
  if (!(await confirm(question + consequence))) return
  await submit(async () => {
    await admitApplication(application.id, load)
    await load()
  })
}
</script>

<template>
  <UserBatchHeader :id="id" :stage="data?.round?.stage" />
  <template v-if="data">
    <PageSection title="名额与题目">
      <div class="places">
        <StatList class="quota" :items="figures" />
        <el-table :data="data.topics" class="topics" size="small" empty-text="没有已通过审核的题目">
          <el-table-column prop="title" label="题目" min-width="200" />
          <el-table-column prop="capacity" label="容量" width="70" />
          <el-table-column prop="occupied" label="已占用" width="70" />
          <el-table-column label="余量" width="70">
            <template #default="{ row }">{{ row.capacity - row.occupied }}</template>
          </el-table-column>
        </el-table>
      </div>
    </PageSection>

    <PageSection title="处理申请">
      <el-alert show-icon :closable="false" v-bind="period" />
      <template v-if="data.round">
        <el-form inline @submit.prevent>
          <el-form-item label="题目">
            <el-select
              v-model="topicId"
              class="select"
              clearable
              placeholder="全部题目"
              @change="search"
            >
              <el-option
                v-for="topic in data.topics"
                :key="topic.id"
                :value="topic.id"
                :label="topic.title"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-checkbox v-model="decidableOnly" @change="search">只看本段可处理的</el-checkbox>
          </el-form-item>
        </el-form>

        <el-table :data="data.applications.items" row-key="id" empty-text="没有符合条件的申请">
          <el-table-column type="expand" label="简介与理由" width="100">
            <template #expand="{ expanded }">
              {{ expanded ? '收起' : '展开' }}
            </template>
            <template #default="{ row }">
              <el-descriptions class="details" :column="1" border label-width="100px">
                <el-descriptions-item label="个人简介">
                  <span class="text">{{ row.studentProfile ?? '—' }}</span>
                </el-descriptions-item>
                <el-descriptions-item label="申请理由">
                  <span class="text">{{ row.applyReason ?? '—' }}</span>
                </el-descriptions-item>
              </el-descriptions>
            </template>
          </el-table-column>
          <el-table-column prop="studentNo" label="学号" width="105" />
          <el-table-column prop="studentName" label="姓名" width="80" />
          <el-table-column prop="majorName" label="专业" min-width="110" />
          <el-table-column prop="className" label="班级" min-width="90" />
          <el-table-column prop="topicTitle" label="题目" min-width="200" />
          <el-table-column prop="roundNo" label="轮次" width="60" />
          <el-table-column prop="preferenceRank" label="志愿序号" width="85" />
          <el-table-column label="状态" min-width="130">
            <template #default="{ row }">
              <StatusTag :status="APPLICATION_STATUSES[(row as TeacherApplication).status]" />
              <p v-if="row.reasonCode" class="hint text">
                {{ returnReason(row as TeacherApplication) }}
              </p>
            </template>
          </el-table-column>
          <el-table-column v-if="decisionsOpen" label="操作" width="125" fixed="right">
            <template #default="{ row }">
              <template v-if="row.decidable">
                <el-button
                  link
                  type="primary"
                  size="small"
                  :disabled="submitting || !!fullReason(row as TeacherApplication)"
                  @click="admit(row as TeacherApplication)"
                >
                  录取
                </el-button>
                <el-button
                  link
                  type="danger"
                  size="small"
                  :disabled="submitting"
                  @click="returning = row as TeacherApplication"
                >
                  退回
                </el-button>
                <p class="hint">{{ fullReason(row as TeacherApplication) }}</p>
              </template>
            </template>
          </el-table-column>
        </el-table>
        <!-- Goes to the last page by itself if the present one does not exist any more -->
        <el-pagination
          v-model:current-page="page"
          layout="total, prev, pager, next"
          :page-size="PAGE_SIZE"
          :total="data.applications.total"
          @current-change="load"
        />
      </template>
    </PageSection>
  </template>

  <ReturnDialog
    v-if="returning"
    :application="returning"
    :reload="load"
    @close="returning = undefined"
  />
</template>

<style scoped>
.places {
  display: flex;
  flex-wrap: wrap;
  gap: 16px 24px;
}

.quota {
  flex: 1 1 480px;
  align-content: flex-start;
}

.topics {
  flex: 1 1 500px;
}

.topics :deep(.el-table__cell) {
  padding: 4px 0;
}

.select {
  width: 280px;
}

/* In line with the heading, not in the middle as the arrow that the word replaces */
:deep(.el-table__expand-column .cell) {
  padding: 0 12px;
  text-align: left;
}

:deep(.el-table__expand-icon) {
  width: auto;
  font-size: 12px;
  color: var(--el-color-primary);
}

/* Can be read without scrolling the table */
.details {
  max-width: 660px;
  padding: 4px 16px;
}
</style>
