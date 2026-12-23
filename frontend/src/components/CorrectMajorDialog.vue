<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { BatchDetails } from '@/api/batches'
import type { Major } from '@/api/majors'
import { correctParticipantMajor, correctStudentMajor, type Participant } from '@/api/participants'
import { snapshotFrozen } from '@/utils/batch'
import ReasonDialog from './ReasonDialog.vue'

const { batch, participant, reload } = defineProps<{
  batch: BatchDetails
  participant: Participant
  majors: Major[]
  reload: () => Promise<void>
}>()
defineEmits<{ close: [] }>()

const frozen = computed(() => snapshotFrozen(batch, participant))
const target = ref<'batch' | 'person'>(frozen.value ? 'person' : 'batch')
const majorId = ref<number>()
const present = computed(() =>
  target.value === 'batch' ? participant.major : (participant.presentMajor ?? participant.major),
)

watch(target, () => (majorId.value = undefined))

async function save(reason: string) {
  const request = { majorId: majorId.value!, reason }
  if (target.value === 'batch') {
    await correctParticipantMajor(batch.id, participant.studentId, request, reload)
  } else {
    await correctStudentMajor(participant.studentId, request)
  }
  await reload()
}
</script>

<template>
  <ReasonDialog
    v-slot="{ errors }"
    :title="`更正专业：${participant.studentNo} ${participant.name}`"
    :request="save"
    :incomplete="!majorId"
    @close="$emit('close')"
  >
    <p>
      名单中的专业决定学生在本批次的配额和选题资格；人员的专业在加入批次时复制到名单，之后更正它不影响已有的名单。
    </p>
    <el-form-item label="更正哪一个">
      <el-radio-group v-model="target">
        <el-radio value="batch" :disabled="!!frozen">本批次名单中的专业</el-radio>
        <el-radio value="person">人员的专业</el-radio>
      </el-radio-group>
      <div v-if="frozen" class="reason">{{ frozen }}</div>
    </el-form-item>
    <el-form-item :label="`改为（现为 ${present.name}）`" :error="errors.majorId">
      <el-select v-model="majorId" filterable placeholder="请选择专业">
        <el-option
          v-for="{ id, name } in majors"
          :key="id"
          :value="id"
          :label="name"
          :disabled="id === present.id"
        />
      </el-select>
    </el-form-item>
  </ReasonDialog>
</template>

<style scoped>
p {
  margin-top: 0;
}

.reason {
  width: 100%;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
