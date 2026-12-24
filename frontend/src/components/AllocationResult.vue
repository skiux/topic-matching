<script setup lang="ts">
import { ref } from 'vue'
import { fetchAllocationResult, type AllocationResult } from '@/api/allocationResult'
import { basisText, missText } from '@/utils/allocation'
import { useRefresh } from '@/utils/refresh'

/** What the allocation has given the student; nothing as long as there is no result (FR-05) */
const { batchId } = defineProps<{ batchId: number }>()

const result = ref<AllocationResult | null>(null)

useRefresh(async () => {
  result.value = await fetchAllocationResult(batchId)
})
</script>

<template>
  <section v-if="result">
    <h2>调剂结果</h2>
    <p>处理顺序第 {{ result.sequenceNo }} 位</p>
    <p v-if="result.matchType === 'UNASSIGNED'">轮到您时没有可分配的题目，由管理员人工安排</p>
    <p v-else>{{ basisText(result) }}：{{ result.topicTitle }}（{{ result.teacherName }}）</p>
    <template v-if="result.preferenceMisses.length">
      <p>未命中的调剂志愿：</p>
      <ul>
        <li v-for="miss in result.preferenceMisses" :key="miss.preferenceRank">
          {{ missText(miss) }}
        </li>
      </ul>
    </template>
    <p>以上是调剂提交时的结果，管理员之后的调整见下方的录取列表。</p>
  </section>
</template>

<style scoped>
section {
  margin-bottom: 24px;
}

h2 {
  margin: 0;
  font-size: 16px;
}
</style>
