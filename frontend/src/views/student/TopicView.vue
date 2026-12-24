<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import { fetchStudentTopic, type StudentTopicDetails } from '@/api/studentTopics'
import ApplyDialog from '@/components/ApplyDialog.vue'
import PageSection from '@/components/PageSection.vue'
import StatList from '@/components/StatList.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useRefresh } from '@/utils/refresh'
import type { Status } from '@/utils/status'
import { APPLIED, isFilling, roundReason, topicReason } from '@/utils/studentTopic'

const { id } = defineProps<{ id: number }>()

const details = ref<StudentTopicDetails>()
const applying = ref(false)

async function load() {
  details.value = await fetchStudentTopic(id)
}

useRefresh(load, () => isFilling(details.value?.round))

/** The list passes its batch and filters on in the address; the topic itself does not tell its batch */
const { batch, ...filters } = useRoute().query
const back = batch
  ? { name: 'student-topics', params: { id: String(batch) }, query: filters }
  : '/student'

/** The present state of the topic for the student; nothing if only the round prevents an application */
const statuses = computed<Status[]>(() => {
  if (!details.value) return []
  const { topic, round } = details.value
  const reason = topicReason(topic)
  const found: Status[] = topic.applied ? [APPLIED] : []
  if (reason) found.push({ text: reason, tone: 'info' })
  else if (!topic.applied && !round.unavailableReason) found.push({ text: '可报', tone: 'success' })
  return found
})

const figures = computed(() => {
  if (!details.value) return []
  const { topic } = details.value
  return [
    { label: '容量', value: topic.capacity },
    { label: '余量', value: topic.remainingPlaces },
    { label: '已报 / 上限', value: `${topic.activeApplications} / ${topic.applicationLimit}` },
  ]
})

const sections = computed<{ title: string; fields: [label: string, value: string | null][] }[]>(
  () => {
    if (!details.value) return []
    const { topic, ...texts } = details.value
    return [
      {
        title: '题目说明',
        fields: [
          ['类型', topic.topicType],
          ['来源', topic.topicSource],
          ['面向专业', texts.eligibleMajors.join('、')],
          ['要求', texts.requirements],
          ['研究内容', texts.content],
          ['审核意见', texts.reviewComment],
        ],
      },
      {
        title: '指导教师',
        fields: [
          ['姓名', topic.teacherName],
          ['职称', texts.teacherTitle],
          ['研究方向', texts.teacherResearchArea],
          ['联系方式', texts.teacherContact],
        ],
      },
    ]
  },
)
</script>

<template>
  <p><RouterLink :to="back">返回列表</RouterLink></p>
  <template v-if="details">
    <div class="title">
      <h1>{{ details.topic.title }}</h1>
      <StatusTag v-for="status in statuses" :key="status.text" :status="status" />
      <el-button
        v-if="!details.topic.applied"
        class="apply"
        type="primary"
        :disabled="!!(details.topic.unavailableReason || details.round.unavailableReason)"
        @click="applying = true"
      >
        填报
      </el-button>
    </div>
    <PageSection>
      <StatList :items="figures" />
      <el-alert
        v-if="details.round.unavailableReason"
        type="info"
        show-icon
        :closable="false"
        :title="roundReason(details.round)"
      />
    </PageSection>
    <PageSection v-for="{ title, fields } in sections" :key="title" :title="title">
      <el-descriptions :column="1" border label-width="120px">
        <el-descriptions-item v-for="[label, value] in fields" :key="label" :label="label">
          <span class="text">{{ value ?? '—' }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </PageSection>
    <ApplyDialog
      v-if="applying"
      :round="details.round"
      :topic="details.topic"
      :reload="load"
      @close="applying = false"
    />
  </template>
</template>

<style scoped>
.title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  margin-top: 4px;
}

.apply {
  margin-left: auto;
}
</style>
