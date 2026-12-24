<script setup lang="ts">
import { computed } from 'vue'
import type { BatchDetails } from '@/api/batches'
import { stageName } from '@/utils/batch'

/** Where a batch stands: its parts from the review of the topics to its end */
const { batch } = defineProps<{ batch: BatchDetails }>()

type State = 'wait' | 'process' | 'success'

const TEXTS: Record<State, string> = { wait: '未开始', process: '进行中', success: '已完成' }
const ROUND_STATES: Record<BatchDetails['rounds'][number]['status'], State> = {
  NOT_STARTED: 'wait',
  IN_PROGRESS: 'process',
  CLOSED: 'success',
}

const steps = computed((): { title: string; state: State; text?: string }[] => {
  const { status, currentStage, rounds } = batch
  const closed = status === 'CLOSED'
  const after = (over: boolean, begun: boolean): State =>
    over ? 'success' : begun ? 'process' : 'wait'

  return [
    {
      title: '出题与审核',
      state: after(closed || !!rounds[0]?.stage, status === 'IN_PROGRESS'),
    },
    ...rounds.map(({ type, roundNo, status, stage }) => ({
      title: type === 'ALLOCATION' ? '调剂' : `第 ${roundNo} 轮`,
      state: ROUND_STATES[status],
      // The present stage, or that the round has been left out
      text:
        stage && (status === 'IN_PROGRESS' || stage === 'SKIPPED')
          ? stageName({ roundNo: null, stage })
          : undefined,
    })),
    {
      title: '人工兜底',
      state: after(closed, !!currentStage && rounds.at(-1)?.status === 'CLOSED'),
    },
    { title: '结束', state: after(closed, false) },
  ]
})
</script>

<template>
  <el-steps align-center>
    <el-step
      v-for="{ title, state, text } in steps"
      :key="title"
      :title="title"
      :status="state"
      :description="text ?? TEXTS[state]"
      :aria-current="state === 'process' ? 'step' : undefined"
    />
  </el-steps>
</template>

<style scoped>
.el-steps :deep(.is-process) {
  color: var(--el-color-primary);
  border-color: currentcolor;
}
</style>
