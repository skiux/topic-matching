<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { fetchTopicQuotas, type TopicQuotas } from '@/api/quotas'
import { fetchTopic, withdrawTopic, type AdminTopic } from '@/api/topics'
import BatchHeader from '@/components/BatchHeader.vue'
import MajorQuotaTable from '@/components/MajorQuotaTable.vue'
import PageSection from '@/components/PageSection.vue'
import RoundLimitForm from '@/components/RoundLimitForm.vue'
import StatusTag from '@/components/StatusTag.vue'
import TopicCapacity from '@/components/TopicCapacity.vue'
import TopicReview from '@/components/TopicReview.vue'
import { batchFrozen } from '@/utils/batch'
import { TOPIC_STATUSES } from '@/utils/status'
import { confirm, useSubmit } from '@/utils/submit'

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
const active = computed(() => status.value === 'PENDING_REVIEW' || status.value === 'APPROVED')

/** Long texts, empty until the teacher has filled them in */
const TEXTS = [
  { key: 'content', label: '研究内容' },
  { key: 'requirements', label: '要求' },
  { key: 'reviewComment', label: '审核意见' },
] as const

async function withdraw() {
  const consequence = '撤下后不能恢复，题目上已提交的志愿会被取消。'
  if (!(await confirm(`确定撤下题目“${topic.value?.title}”吗？${consequence}`, true))) return
  await submit(async () => {
    await withdrawTopic(id, load)
    await load()
  })
}
</script>

<template>
  <template v-if="details && topic && quotas && batch">
    <BatchHeader :batch="batch" />
    <el-alert v-if="frozen" type="info" show-icon :closable="false" :title="frozen" />

    <PageSection :title="topic.title">
      <template #actions>
        <RouterLink :to="{ name: 'batch-logs', params: { id: batch.id }, query: { topicId: id } }">
          本题的流水
        </RouterLink>
      </template>
      <el-descriptions :column="2" label-width="96px" border>
        <el-descriptions-item label="教师">
          {{ details.teacherName }}（{{ details.teacherNo }}）
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <StatusTag :status="TOPIC_STATUSES[topic.reviewStatus]" :code="topic.reviewStatus" />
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
    </PageSection>

    <PageSection
      v-if="status === 'PENDING_REVIEW'"
      title="审核"
      hint="教师可以看到审核意见；题目发布后，学生也可以看到。"
    >
      <TopicReview :topic-id="id" :reload="load" />
    </PageSection>

    <PageSection
      title="容量"
      hint="容量不能低于已占用的数量，同一教师有效题目的容量之和不能超过教师名额；轮次进行中只能调增。"
    >
      <el-alert
        v-if="!active"
        type="info"
        show-icon
        :closable="false"
        title="只有待审核和已通过的题目可以调整容量"
      />
      <TopicCapacity :quotas="quotas" :disabled="!active || !!frozen" :reload="load" />
    </PageSection>

    <template v-if="status === 'APPROVED'">
      <PageSection
        title="专业配额"
        hint="配额是上限，各专业配额之和可以大于题目容量。覆盖值不能低于该专业已占用的数量，不能高于题目容量，留空表示用计算配额；轮次进行中只能调增。修改后须填写原因。"
      >
        <MajorQuotaTable :quotas="quotas" :disabled="!!frozen" :reload="load" />
      </PageSection>
      <PageSection
        title="选报上限"
        hint="每轮最多可以有多少名学生选报本题；该轮填报开始后不能再修改。调剂轮的上限保存后不能恢复为默认，可以改填参与学生人数。"
      >
        <RoundLimitForm
          v-for="limit in quotas.rounds"
          :key="limit.roundId"
          :batch="batch"
          :topic-id="id"
          :limit="limit"
          :reload="load"
        />
      </PageSection>
    </template>
    <PageSection v-else title="专业配额">
      <el-alert
        type="info"
        show-icon
        :closable="false"
        title="只有已通过的题目有专业配额和选报上限"
      />
    </PageSection>

    <PageSection
      v-if="status !== 'WITHDRAWN' && !frozen"
      title="撤下"
      hint="撤下后不能恢复，题目上已提交的志愿会被取消。"
    >
      <el-alert
        v-if="topic.occupied"
        type="info"
        show-icon
        :closable="false"
        title="题目上有录取，须先解除录取"
      />
      <div>
        <el-button
          type="danger"
          plain
          :disabled="!!topic.occupied"
          :loading="submitting"
          @click="withdraw"
        >
          撤下题目
        </el-button>
      </div>
    </PageSection>
  </template>
</template>
