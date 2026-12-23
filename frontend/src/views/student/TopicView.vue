<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import { fetchStudentTopic, type StudentTopicDetails } from '@/api/studentTopics'
import ApplyDialog from '@/components/ApplyDialog.vue'
import { useRefresh } from '@/utils/refresh'
import { isFilling, roundReason, topicReason } from '@/utils/studentTopic'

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

const fields = computed<[label: string, value: string | number | null][]>(() => {
  if (!details.value) return []
  const { topic, ...texts } = details.value
  return [
    ['类型', topic.topicType],
    ['来源', topic.topicSource],
    ['要求', texts.requirements],
    ['研究内容', texts.content],
    ['面向专业', texts.eligibleMajors.join('、')],
    ['容量', topic.capacity],
    ['余量', topic.remainingPlaces],
    ['已报 / 上限', `${topic.activeApplications} / ${topic.applicationLimit}`],
    ['审核意见', texts.reviewComment],
    ['指导教师', topic.teacherName],
    ['职称', texts.teacherTitle],
    ['研究方向', texts.teacherResearchArea],
    ['联系方式', texts.teacherContact],
  ]
})
</script>

<template>
  <p><RouterLink :to="back">返回列表</RouterLink></p>
  <template v-if="details">
    <h1>{{ details.topic.title }}</h1>
    <p v-if="details.topic.applied"><el-tag>本人已报</el-tag></p>
    <p v-if="details.topic.unavailableReason">不可选：{{ topicReason(details.topic) }}</p>
    <p v-if="details.round.unavailableReason">{{ roundReason(details.round) }}</p>
    <p v-if="!details.topic.applied">
      <el-button
        type="primary"
        :disabled="!!(details.topic.unavailableReason || details.round.unavailableReason)"
        @click="applying = true"
      >
        填报
      </el-button>
    </p>
    <el-descriptions :column="1" border label-width="120px">
      <el-descriptions-item v-for="[label, value] in fields" :key="label" :label="label">
        <span class="text">{{ value ?? '—' }}</span>
      </el-descriptions-item>
    </el-descriptions>
    <ApplyDialog
      v-if="applying"
      :round-id="details.round.id"
      :topic="details.topic"
      :reload="load"
      @close="applying = false"
    />
  </template>
</template>

<style scoped>
.text {
  white-space: pre-wrap;
}
</style>
