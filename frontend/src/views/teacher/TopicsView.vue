<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  createTopic,
  fetchTeacherTopics,
  submitTopic,
  updateTopic,
  withdrawTopic,
  type TeacherTopics,
  type Topic,
  type TopicRequest,
} from '@/api/teacherTopics'
import PageSection from '@/components/PageSection.vue'
import StatList from '@/components/StatList.vue'
import StatusTag from '@/components/StatusTag.vue'
import TopicDialog from '@/components/TopicDialog.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'
import { TOPIC_STATUSES } from '@/utils/status'
import { confirm, useSubmit } from '@/utils/submit'
import { formatTime } from '@/utils/time'

const { id } = defineProps<{ id: number }>()

const { submitting, errors, submit } = useSubmit()
const data = ref<TeacherTopics>()
/** What the dialog shows, without a topic for a new one; undefined while it is closed */
const opened = ref<{ topic?: Topic }>()

async function load() {
  data.value = await fetchTeacherTopics(id)
}

onMounted(load)

const period = computed(() => {
  if (!data.value) return undefined
  const { editable, topicReview } = data.value
  if (!topicReview) return '题目已发布，内容和容量不能再修改，也不能再新增或撤下。'
  const end = formatTime(topicReview.endAt)
  return editable
    ? `现在可以新增、修改和提交题目，${end}（北京时间）截止。`
    : `只能在出题与审核期内新增、修改和提交题目：${formatTime(topicReview.startAt)} 至 ${end}（北京时间）。题目发布前仍可以撤下。`
})

const figures = computed(() => {
  if (!data.value) return []
  const { quota, quotaOccupied, validCapacitySum } = data.value
  return [
    { label: '名额', value: quota },
    { label: '已占用', value: quotaOccupied },
    { label: '待审核和已通过的容量', value: validCapacitySum },
  ]
})

const canEdit = (topic?: Topic) => !!data.value?.editable && !topic?.occupied

function open(topic?: Topic) {
  errors.value = {}
  opened.value = { topic }
}

async function save(topic: Topic | undefined, request: TopicRequest) {
  const text = '这道题目已通过审核，修改后须重新审核。确定保存吗？'
  if (topic?.reviewStatus === 'APPROVED' && !(await confirm(text))) return
  await submit(async () => {
    if (topic) await updateTopic(topic.id, request, load)
    else await createTopic(id, request, load)
    opened.value = undefined
    await load()
  })
}

async function submitForReview(topic: Topic) {
  try {
    await submit(async () => {
      await submitTopic(topic.id, load)
      await load()
    })
  } catch (error) {
    // Texts are missing: the form shows which ones
    if (Object.keys(errors.value).length) opened.value = { topic }
    throw error
  }
}

async function withdraw(topic: Topic) {
  if (!(await confirm(`确定撤下题目“${topic.title}”吗？撤下后不能恢复，也不再显示。`, true))) return
  await submit(async () => {
    await withdrawTopic(topic.id, load)
    await load()
  })
}
</script>

<template>
  <UserBatchHeader :id="id" />
  <PageSection v-if="data" title="我的题目">
    <template #actions>
      <el-button type="primary" :disabled="!data.editable" @click="open()">新增题目</el-button>
    </template>
    <el-alert type="info" show-icon :closable="false" :title="period" />
    <StatList :items="figures" />
    <p v-if="data.topicReview" class="hint">待审核和已通过的题目容量之和不能超过名额。</p>

    <el-table :data="data.topics" row-key="id" empty-text="暂无题目">
      <el-table-column label="名称" min-width="190">
        <template #default="{ row }">
          {{ row.title }}
          <p v-if="data.topicReview && row.occupied" class="hint">
            题目上有录取，须先由管理员解除，才能修改或撤下
          </p>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="84">
        <template #default="{ row }">
          <StatusTag :status="TOPIC_STATUSES[(row as Topic).reviewStatus]" />
        </template>
      </el-table-column>
      <el-table-column label="审核意见" min-width="130">
        <template #default="{ row }">
          <span class="text">{{ row.reviewComment ?? '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="capacity" label="容量" width="56" />
      <el-table-column prop="occupied" label="已占用" width="68" />
      <el-table-column label="操作" :width="data.topicReview ? 158 : 70" fixed="right">
        <template #default="{ row }">
          <el-button
            link
            type="primary"
            size="small"
            :disabled="submitting"
            @click="open(row as Topic)"
          >
            {{ canEdit(row as Topic) ? '修改' : '查看' }}
          </el-button>
          <el-button
            v-if="['DRAFT', 'RETURNED'].includes(row.reviewStatus)"
            link
            type="primary"
            size="small"
            :disabled="submitting || !data.editable"
            @click="submitForReview(row as Topic)"
          >
            提交审核
          </el-button>
          <el-button
            v-if="data.topicReview"
            link
            type="danger"
            size="small"
            :disabled="submitting || row.occupied > 0"
            @click="withdraw(row as Topic)"
          >
            撤下
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </PageSection>

  <TopicDialog
    v-if="data && opened"
    :topic="opened.topic"
    :majors="data.majors"
    :readonly="!canEdit(opened.topic)"
    :submitting="submitting"
    :errors="errors"
    @save="save(opened.topic, $event)"
    @close="opened = undefined"
  />
</template>
