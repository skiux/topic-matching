<script setup lang="ts">
import { computed } from 'vue'
import type { QuotaStatistics } from '@/api/quotas'

/** The free places of a batch against the students who still need one (decision 0007, item 8) */
const { statistics } = defineProps<{ statistics: QuotaStatistics }>()

const rows = computed(() => [
  {
    name: '全部专业',
    places: statistics.topicCapacity,
    occupied: statistics.topicOccupied,
    freePlaces: statistics.freePlaces,
    unmatched: statistics.unmatched,
  },
  ...statistics.majors.map(({ majorName, quota, ...rest }) => ({
    ...rest,
    name: majorName,
    places: quota,
  })),
])
</script>

<template>
  <p>教师名额合计 {{ statistics.teacherCapacity }}，已占用 {{ statistics.teacherOccupied }}。</p>
  <el-table :data="rows">
    <el-table-column prop="name" label="专业" />
    <el-table-column prop="places" label="容量或配额之和" />
    <el-table-column prop="occupied" label="已占用" />
    <el-table-column prop="freePlaces" label="可录余量" />
    <el-table-column prop="unmatched" label="未匹配人数" />
    <el-table-column label="供需">
      <template #default="{ row }">
        <el-tag v-if="row.freePlaces < row.unmatched" type="danger">
          不足 {{ row.unmatched - row.freePlaces }}
        </el-tag>
        <template v-else>足够</template>
      </template>
    </el-table-column>
  </el-table>
  <p class="hint">
    只计已通过的题目。配额是上限，各专业配额之和可以大于题目容量；专业的可录余量按每题的题目余量和该专业配额余量中较小的一个合计。
  </p>
</template>

<style scoped>
p {
  font-size: 14px;
}

.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
