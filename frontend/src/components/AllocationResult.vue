<script setup lang="ts">
import { ref } from 'vue'
import { fetchAllocationResult, type AllocationResult } from '@/api/allocationResult'
import PageSection from '@/components/PageSection.vue'
import StatusTag from '@/components/StatusTag.vue'
import { missText } from '@/utils/allocation'
import { useRefresh } from '@/utils/refresh'
import { MATCH_TYPES } from '@/utils/status'

/** What the allocation has given the student; nothing as long as there is no result (FR-05) */
const { batchId } = defineProps<{ batchId: number }>()

const result = ref<AllocationResult | null>(null)

useRefresh(async () => {
  result.value = await fetchAllocationResult(batchId)
})

function resultText(allocated: AllocationResult) {
  const { matchType, preferenceRank, topicTitle, teacherName, matchStatus } = allocated
  if (matchType === 'UNASSIGNED') {
    const next = matchStatus === 'EXCLUDED' ? '您已退出本批次' : '由管理员人工安排'
    return `轮到您时没有可分配的题目，${next}`
  }
  return `${preferenceRank ? `第 ${preferenceRank} 志愿：` : ''}${topicTitle}（${teacherName}）`
}
</script>

<template>
  <PageSection
    v-if="result"
    title="调剂结果"
    hint="以下是调剂提交时的结果，管理员之后的调整见下方的录取列表。"
  >
    <el-descriptions :column="1" border label-width="120px">
      <el-descriptions-item label="处理顺序">第 {{ result.sequenceNo }} 位</el-descriptions-item>
      <el-descriptions-item label="结果">
        <StatusTag :status="MATCH_TYPES[result.matchType]" />
        <span class="result">{{ resultText(result) }}</span>
      </el-descriptions-item>
      <el-descriptions-item v-if="result.preferenceMisses.length" label="未命中的志愿">
        <ul>
          <li v-for="miss in result.preferenceMisses" :key="miss.preferenceRank">
            {{ missText(miss) }}
          </li>
        </ul>
      </el-descriptions-item>
    </el-descriptions>
  </PageSection>
</template>

<style scoped>
ul {
  padding: 0;
  list-style: none;
}

.result {
  margin-left: 8px;
}
</style>
