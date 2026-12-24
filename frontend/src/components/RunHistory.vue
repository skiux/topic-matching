<script setup lang="ts">
import type { AllocationRun } from '@/api/allocations'
import { RUN_STATUSES } from '@/utils/status'
import { formatTime } from '@/utils/time'
import StatusTag from './StatusTag.vue'

/** What has become of an allocation run, by whom and when */
defineProps<{ run: AllocationRun }>()
</script>

<template>
  <div class="history">
    <StatusTag :status="RUN_STATUSES[run.status]" :code="run.status" />
    <span>冻结：{{ run.triggeredBy }}，{{ formatTime(run.startedAt) }}（北京时间）</span>
    <span v-if="run.committedAt">
      提交：{{ run.committedBy }}，{{ formatTime(run.committedAt) }}（北京时间）
    </span>
    <template v-if="run.voidedAt">
      <span>作废：{{ run.voidedBy ?? '系统' }}，{{ formatTime(run.voidedAt) }}（北京时间）</span>
      <!-- The system gives an error code as its reason -->
      <span class="text">原因：{{ run.voidedBy ? run.voidReason : '提交时数据与快照不一致' }}</span>
    </template>
  </div>
</template>

<style scoped>
.history {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 16px;
  font-size: 13px;
}
</style>
