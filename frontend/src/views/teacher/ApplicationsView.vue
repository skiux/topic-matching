<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  admitApplication,
  listTeacherApplications,
  type TeacherApplication,
  type TeacherApplications,
} from '@/api/teacherApplications'
import ReturnDialog from '@/components/ReturnDialog.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { PAGE_SIZE } from '@/utils/pages'
import { useRefresh } from '@/utils/refresh'
import { applicationStatus } from '@/utils/selection'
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

const period = computed(() => {
  const round = data.value?.round
  if (!round) return '第一轮填报开始后可以查看申请'
  if (!round.processedRank) return '申请只能在处理分段中录取或退回，现在只能查看'
  return round.open
    ? `本段处理志愿序号为 ${round.processedRank} 的申请`
    : '本段已截止，等待管理员推进，不能再录取或退回'
})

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
  <h1>处理申请</h1>
  <template v-if="data">
    <p>名额 {{ data.quota }}，已占用 {{ data.quotaOccupied }}</p>
    <el-table :data="data.topics" class="topics" size="small" empty-text="没有已通过审核的题目">
      <el-table-column prop="title" label="题目" />
      <el-table-column prop="capacity" label="容量" width="80" />
      <el-table-column prop="occupied" label="已占用" width="80" />
      <el-table-column label="余量" width="80">
        <template #default="{ row }">{{ row.capacity - row.occupied }}</template>
      </el-table-column>
    </el-table>

    <p>{{ period }}</p>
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
          <template #default="{ row }">
            <el-descriptions :column="1" border label-width="100px">
              <el-descriptions-item label="个人简介">
                <span class="text">{{ row.studentProfile ?? '—' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="申请理由">
                <span class="text">{{ row.applyReason ?? '—' }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </template>
        </el-table-column>
        <el-table-column prop="studentNo" label="学号" width="120" />
        <el-table-column prop="studentName" label="姓名" width="100" />
        <el-table-column prop="majorName" label="专业" />
        <el-table-column prop="className" label="班级" />
        <el-table-column prop="topicTitle" label="题目" min-width="140" />
        <el-table-column prop="roundNo" label="轮次" width="60" />
        <el-table-column prop="preferenceRank" label="志愿序号" width="90" />
        <el-table-column label="状态" min-width="140">
          <template #default="{ row }">
            {{ applicationStatus(row as TeacherApplication) }}
            <div v-if="row.reasonText" class="text reason">理由：{{ row.reasonText }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150">
          <template #default="{ row }">
            <template v-if="row.decidable && data.round.open">
              <el-button
                size="small"
                type="primary"
                :disabled="submitting || !!fullReason(row as TeacherApplication)"
                @click="admit(row as TeacherApplication)"
              >
                录取
              </el-button>
              <el-button
                size="small"
                type="warning"
                :disabled="submitting"
                @click="returning = row as TeacherApplication"
              >
                退回
              </el-button>
              <div class="reason">{{ fullReason(row as TeacherApplication) }}</div>
            </template>
          </template>
        </el-table-column>
      </el-table>
      <!-- Goes to the last page by itself if the present one does not exist any more -->
      <el-pagination
        v-model:current-page="page"
        class="pages"
        layout="total, prev, pager, next"
        :page-size="PAGE_SIZE"
        :total="data.applications.total"
        @current-change="load"
      />
    </template>
  </template>

  <ReturnDialog
    v-if="returning"
    :application="returning"
    :reload="load"
    @close="returning = undefined"
  />
</template>

<style scoped>
.topics {
  max-width: 640px;
}

.select {
  width: 280px;
}

.text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.reason {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.pages {
  margin-top: 16px;
}
</style>
