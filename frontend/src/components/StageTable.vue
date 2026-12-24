<script setup lang="ts">
import type { BatchDetails, StageWindow } from '@/api/batches'
import { stageName, windowFrozen } from '@/utils/batch'
import { formatTime } from '@/utils/time'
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
  <el-table :data="stages" :row-key="stageName">
    <el-table-column label="阶段" min-width="180" :formatter="stageName" />
    <el-table-column v-for="{ key, label } in TIMES" :key="key" :label="label" min-width="216">
      <!-- One element in either case: of several ones the table renders a second set, invisible and
           empty, and a required field in it would keep the form from being submitted -->
      <template #default="{ row, $index }">
        <span v-if="windowFrozen(batch, row as StageWindow)">
          {{ formatTime((row as StageWindow)[key]) }}
        </span>
        <div v-else>
          <TimeInput
            v-model="(row as StageWindow)[key]"
            :aria-label="`${stageName(row as StageWindow)}的${label}`"
          />
          <div class="error">{{ errors[`stages[${$index}].${key}`] }}</div>
        </div>
      </template>
    </el-table-column>
  </el-table>
</template>

<style scoped>
.el-input {
  max-width: 220px;
}
</style>
