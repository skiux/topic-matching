<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { fetchTopicQuotas, type TopicQuotas } from '@/api/quotas'
import { fetchTopic, withdrawTopic, type AdminTopic } from '@/api/topics'
import BatchHeader from '@/components/BatchHeader.vue'
import MajorQuotaTable from '@/components/MajorQuotaTable.vue'
import RoundLimitForm from '@/components/RoundLimitForm.vue'
import TopicCapacity from '@/components/TopicCapacity.vue'
import TopicReview from '@/components/TopicReview.vue'
import { batchFrozen } from '@/utils/batch'
import { confirm, useSubmit } from '@/utils/submit'
import { reviewStatusText } from '@/utils/topic'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()

const details = ref<AdminTopic>()
const quotas = ref<TopicQuotas>()
const batch = ref<BatchDetails>()
const topic = computed(() => details.value?.topic)

async function load() {
  const [newDetails, newQuotas] = await Promise.all([fetchTopic(id), fetchTopicQuotas(id)])
  batch.value = await fetchBatch(newDetails.batchId)
  details.value = newDetails
  quotas.value = newQuotas
}

onMounted(load)

const frozen = computed(() => batch.value && batchFrozen(batch.value))
const status = computed(() => topic.value?.reviewStatus)
const capacityFrozen = computed(() =>
  status.value === 'PENDING_REVIEW' || status.value === 'APPROVED'
    ? frozen.value
    : '只有待审核和已通过的题目可以调整容量',
)
const withdrawalRefused = computed(
  () => frozen.value ?? (topic.value?.occupied ? '题目上有录取，须先解除录取' : undefined),
)

/** Long texts, empty until the teacher has filled them in */
const TEXTS = [
  { key: 'content', label: '研究内容' },
  { key: 'requirements', label: '要求' },
  { key: 'reviewComment', label: '审核意见' },
] as const

async function withdraw() {
  const consequence = '撤下后不能恢复，题目上已提交的志愿会被取消。'
  if (!(await confirm(`确定撤下题目“${topic.value?.title}”吗？${consequence}`))) return
  await submit(async () => {
    await withdrawTopic(id, load)
    await load()
  })
}
</script>

<template>
  <template v-if="details && topic && quotas && batch">
    <BatchHeader :batch="batch" />
    <h2>{{ topic.title }}</h2>
    <el-descriptions :column="2" border>
      <el-descriptions-item label="教师">
        {{ details.teacherName }}（{{ details.teacherNo }}）
      </el-descriptions-item>
      <el-descriptions-item label="状态">
        {{ reviewStatusText(topic.reviewStatus) }}
      </el-descriptions-item>
      <el-descriptions-item label="类型">{{ topic.topicType ?? '—' }}</el-descriptions-item>
      <el-descriptions-item label="来源">{{ topic.topicSource ?? '—' }}</el-descriptions-item>
      <el-descriptions-item label="面向专业" :span="2">
        {{ topic.eligibleMajors.map(({ name }) => name).join('、') }}
      </el-descriptions-item>
      <el-descriptions-item v-for="{ key, label } in TEXTS" :key="key" :label="label" :span="2">
        <div class="text">{{ topic[key] ?? '—' }}</div>
      </el-descriptions-item>
    </el-descriptions>
    <p>
      <RouterLink :to="{ name: 'batch-logs', params: { id: batch.id }, query: { topicId: id } }">
        本题的流水
      </RouterLink>
    </p>
    <p v-if="status !== 'WITHDRAWN'">
      <el-button
        type="danger"
        :disabled="!!withdrawalRefused"
        :loading="submitting"
        @click="withdraw"
      >
        撤下题目
      </el-button>
      <span class="reason">{{ withdrawalRefused }}</span>
    </p>

    <template v-if="status === 'PENDING_REVIEW'">
      <h2>审核</h2>
      <TopicReview :topic-id="id" :reload="load" />
    </template>

    <h2>容量</h2>
    <TopicCapacity :quotas="quotas" :frozen="capacityFrozen" :reload="load" />

    <h2>专业配额</h2>
    <template v-if="status === 'APPROVED'">
      <MajorQuotaTable :quotas="quotas" :frozen="frozen" :reload="load" />

      <h2>选报上限</h2>
      <p class="reason">每轮最多可以有多少名学生选报本题；该轮填报开始后不能再修改。</p>
      <RoundLimitForm
        v-for="limit in quotas.rounds"
        :key="limit.roundId"
        :batch="batch"
        :topic-id="id"
        :limit="limit"
        :reload="load"
      />
    </template>
    <p v-else class="reason">只有已通过的题目有专业配额和选报上限。</p>
  </template>
</template>

<style scoped>
.text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.reason {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

span.reason {
  margin-left: 12px;
}
</style>
