<script setup lang="ts">
import type { BatchDetails, StageWindow } from '@/api/batches'
import { stageText, windowFrozen } from '@/utils/batch'
import TimeInput from './TimeInput.vue'

/** The time windows of a batch (FR-01), to be used inside a form */
defineProps<{ batch: BatchDetails; errors: Record<string, string> }>()
const stages = defineModel<StageWindow[]>({ required: true })

const TIMES = [
  { key: 'startAt', label: '开始时间' },
  { key: 'endAt', label: '结束时间' },
] as const
</script>

<template>
  <table>
    <thead>
      <tr>
        <th>阶段</th>
        <th v-for="{ key, label } in TIMES" :key="key">{{ label }}</th>
        <th></th>
      </tr>
    </thead>
    <tbody>
      <tr v-for="(window, i) in stages" :key="stageText(window)">
        <td>{{ stageText(window) }}</td>
        <td v-for="{ key, label } in TIMES" :key="key">
          <TimeInput
            v-model="window[key]"
            :aria-label="`${stageText(window)}的${label}`"
            :disabled="!!windowFrozen(batch, window) || undefined"
          />
          <div class="error">{{ errors[`stages[${i}].${key}`] }}</div>
        </td>
        <td class="reason">{{ windowFrozen(batch, window) }}</td>
      </tr>
    </tbody>
  </table>
</template>

<style scoped>
table {
  margin-bottom: 16px;
  font-size: 14px;
}

th,
td {
  padding: 4px 16px 4px 0;
  text-align: left;
}

.error {
  font-size: 12px;
  color: var(--el-color-danger);
}

.reason {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
