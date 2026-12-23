<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  advanceRound,
  fetchAdvancePreview,
  type AdvancePreview,
  type BatchDetails,
} from '@/api/batches'
import { useSubmit } from '@/utils/submit'
import { formatTime } from '@/utils/time'

type Supply = NonNullable<AdvancePreview['supply']>

/** Shows what happens when the first round begins and begins it after a confirmation (FR-04) */
const { roundId, reviewEndAt } = defineProps<{ roundId: number; reviewEndAt?: string }>()
const emit = defineEmits<{ close: []; advanced: [batch: BatchDetails]; conflict: [] }>()

const { submitting, submit } = useSubmit()
const preview = ref<AdvancePreview & { supply: Supply }>()
const reason = ref('')

onMounted(async () => {
  const { supply, ...rest } = await fetchAdvancePreview(roundId)
  // It is always there before a round begins
  preview.value = { ...rest, supply: supply! }
})

const early = computed(() => !!reviewEndAt && Date.now() < Date.parse(reviewEndAt))
const enough = computed(
  () => !!preview.value && preview.value.supply.freePlaces >= preview.value.supply.unmatched,
)
const isShort = (major: Supply['majors'][number]) => major.freePlaces < major.unmatched
const needsReason = computed(() => enough.value && !!preview.value?.supply.majors.some(isShort))

function advance() {
  return submit(async () => {
    const request = {
      currentStage: preview.value!.currentStage,
      confirmationReason: needsReason.value ? reason.value : null,
    }
    emit('advanced', await advanceRound(roundId, request, () => emit('conflict')))
  })
}
</script>

<template>
  <el-dialog
    :model-value="true"
    title="推进到第一轮填报"
    width="560px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <template v-if="preview">
      <p>推进后题目发布，学生可以开始填报。题目内容、面向专业和参与名单不能再像现在这样修改。</p>
      <p v-if="early">
        出题与审核期原定
        {{ formatTime(reviewEndAt!) }} 结束，现在推进会提前结束，教师不能再提交题目。
      </p>
      <p v-if="preview.topicsToWithdraw">
        {{ preview.topicsToWithdraw }} 道没有通过审核的题目会被撤下。
      </p>
      <p>可录名额 {{ preview.supply.freePlaces }} / 未匹配人数 {{ preview.supply.unmatched }}</p>
      <p v-if="!enough" class="error">名额不足，不能推进。请先调整教师名额、题目容量或题目。</p>
      <table>
        <thead>
          <tr>
            <th>专业</th>
            <th>可录名额</th>
            <th>未匹配人数</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="major in preview.supply.majors" :key="major.majorId">
            <td>{{ major.majorName }}</td>
            <td>{{ major.freePlaces }}</td>
            <td>{{ major.unmatched }}</td>
            <td class="error">{{ isShort(major) ? '不足' : '' }}</td>
          </tr>
        </tbody>
      </table>
      <el-form label-position="top" @submit.prevent="advance">
        <el-form-item v-if="needsReason" label="部分专业的名额不足，仍要推进的原因">
          <el-input v-model="reason" type="textarea" maxlength="500" show-word-limit required />
        </el-form-item>
        <el-button type="primary" native-type="submit" :disabled="!enough" :loading="submitting">
          确认推进
        </el-button>
        <el-button @click="emit('close')">取消</el-button>
      </el-form>
    </template>
  </el-dialog>
</template>

<style scoped>
table {
  margin-bottom: 16px;
}

th,
td {
  padding: 4px 24px 4px 0;
  text-align: left;
}

.error {
  color: var(--el-color-danger);
}
</style>
