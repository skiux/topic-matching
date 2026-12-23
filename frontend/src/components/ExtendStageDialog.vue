<script setup lang="ts">
import { ref } from 'vue'
import { extendStage, type BatchDetails, type StageWindow } from '@/api/batches'
import { stageText } from '@/utils/batch'
import { formatTime } from '@/utils/time'
import ReasonDialog from './ReasonDialog.vue'
import TimeInput from './TimeInput.vue'

/** Lets the present stage of a batch end later (FR-04) */
const { batchId, window } = defineProps<{ batchId: number; window: StageWindow }>()
const emit = defineEmits<{ close: []; extended: [batch: BatchDetails]; conflict: [] }>()

const endAt = ref(window.endAt)

async function extend(reason: string) {
  const { roundNo, stage } = window
  const request = { stage: { roundNo, stage }, endAt: endAt.value, reason }
  emit('extended', await extendStage(batchId, request, () => emit('conflict')))
}
</script>

<template>
  <ReasonDialog
    v-slot="{ errors }"
    :title="`延长${stageText(window)}`"
    :request="extend"
    :incomplete="!endAt"
    @close="emit('close')"
  >
    <p>现在的截止时间为 {{ formatTime(window.endAt) }}（北京时间）。之后各阶段会顺延同样的时长。</p>
    <el-form-item label="新的截止时间（北京时间）" :error="errors.endAt">
      <TimeInput v-model="endAt" />
    </el-form-item>
  </ReasonDialog>
</template>

<style scoped>
p {
  margin-top: 0;
}
</style>
