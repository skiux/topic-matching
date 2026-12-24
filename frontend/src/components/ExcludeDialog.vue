<script setup lang="ts">
import { excludeParticipant, readmitParticipant, type Participant } from '@/api/participants'
import ReasonDialog from './ReasonDialog.vue'

/** Takes a student out of the batch, or lets an excluded one take part again (FR-14) */
const { batchId, participant, reload } = defineProps<{
  batchId: number
  participant: Participant
  reload: () => Promise<void>
}>()
const emit = defineEmits<{ close: [] }>()

const excluded = participant.matchStatus === 'EXCLUDED'

/** Also after a conflict, because the student has another status then */
async function finish() {
  emit('close')
  await reload()
}

async function save(reason: string) {
  const change = excluded ? readmitParticipant : excludeParticipant
  await change(batchId, participant.studentId, reason, finish)
  await finish()
}
</script>

<template>
  <ReasonDialog
    :title="`${excluded ? '取消排除' : '标记排除'}：${participant.studentNo} ${participant.name}`"
    :request="save"
    @close="emit('close')"
  >
    <p v-if="excluded">学生重新参加本批次，已取消的志愿不恢复。</p>
    <p v-else>该生已提交的志愿会被取消，之后不参加本批次。</p>
  </ReasonDialog>
</template>

<style scoped>
p {
  margin-top: 0;
}
</style>
