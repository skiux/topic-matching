<script setup lang="ts">
import type { Batch } from '@/api/batches'
import StatusTag from '@/components/StatusTag.vue'
import { deadline, stageName } from '@/utils/batch'
import { BATCH_STATUSES } from '@/utils/status'

/** The head of all pages of a batch; the slot holds the links between them */
defineProps<{
  /** Missing while it is being loaded */
  batch?: Pick<Batch, 'name' | 'status' | 'currentStage'>
  /** Of the status, for administrators, see StatusTag */
  code?: string
  /** Of the present stage; some stages have none */
  endAt?: string | null
}>()
</script>

<template>
  <header>
    <p class="hint">
      <RouterLink to="/">批次</RouterLink><template v-if="batch"> / {{ batch.name }}</template>
    </p>
    <template v-if="batch">
      <div class="title">
        <h1>{{ batch.name }}</h1>
        <StatusTag :status="BATCH_STATUSES[batch.status]" :code="code" />
      </div>
      <p v-if="batch.currentStage" class="stage">
        当前阶段：<strong>{{ stageName(batch.currentStage) }}</strong>
        <span v-if="endAt" class="hint">{{ deadline(endAt) }}</span>
      </p>
    </template>
    <slot />
  </header>
</template>

<style scoped>
header {
  padding: 16px 24px 0;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
}

.title {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 4px 0;
}

.stage .hint {
  margin-left: 12px;
}
</style>
