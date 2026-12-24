<script setup lang="ts">
import { computed } from 'vue'
import type { QuotaStatistics } from '@/api/quotas'
import { enough } from '@/utils/supply'
import StatList from './StatList.vue'

/** The free places of a batch against the students who still need one (decision 0007, item 8) */
const { statistics } = defineProps<{ statistics: QuotaStatistics }>()

type Places = Pick<QuotaStatistics, 'freePlaces' | 'unmatched'>

function balance(places: Places): string {
  return enough(places) ? '足够' : `不足 ${places.unmatched - places.freePlaces}`
}

const total = computed(() => [
  { label: '题目容量', value: statistics.topicCapacity },
  { label: '已占用', value: statistics.topicOccupied },
  { label: '可录余量', value: statistics.freePlaces },
  { label: '未匹配人数', value: statistics.unmatched },
  { label: '供需', value: balance(statistics), danger: !enough(statistics) },
])
</script>

<template>
  <StatList :items="total" />
  <el-table :data="statistics.majors" row-key="majorId">
    <el-table-column prop="majorName" label="专业" min-width="140" />
    <el-table-column prop="quota" label="配额之和" min-width="90" />
    <el-table-column prop="occupied" label="已占用" min-width="80" />
    <el-table-column prop="freePlaces" label="可录余量" min-width="90" />
    <el-table-column prop="unmatched" label="未匹配人数" min-width="100" />
    <el-table-column label="供需" min-width="90">
      <template #default="{ row }">
        <el-tag v-if="!enough(row as Places)" type="danger" disable-transitions>{{
          balance(row as Places)
        }}</el-tag>
        <template v-else>足够</template>
      </template>
    </el-table-column>
  </el-table>
</template>
