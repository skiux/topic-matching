<script setup lang="ts">
import type { AllocationRun } from '@/api/allocations'
import { formatTime } from '@/utils/time'

/** What has become of an allocation run, by whom and when */
defineProps<{ run: AllocationRun }>()

const STATUS_NAMES: Record<AllocationRun['status'], string> = {
  PLANNED: '方案',
  COMMITTED: '已提交',
  VOIDED: '已作废',
}
</script>

<template>
  <div>状态：{{ STATUS_NAMES[run.status] }}（{{ run.status }}）</div>
  <div>冻结：{{ run.triggeredBy }}，{{ formatTime(run.startedAt) }}（北京时间）</div>
  <div v-if="run.committedAt">
    提交：{{ run.committedBy }}，{{ formatTime(run.committedAt) }}（北京时间）
  </div>
  <template v-if="run.voidedAt">
    <div>作废：{{ run.voidedBy ?? '系统' }}，{{ formatTime(run.voidedAt) }}（北京时间）</div>
    <!-- The system gives an error code as its reason -->
    <div class="reason">原因：{{ run.voidedBy ? run.voidReason : '提交时数据与快照不一致' }}</div>
  </template>
</template>

<style scoped>
.reason {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
