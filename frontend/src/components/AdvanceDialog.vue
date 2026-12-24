<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  advanceRound,
  fetchAdvancePreview,
  type AdvancePreview,
  type BatchDetails,
} from '@/api/batches'
import { stageName } from '@/utils/batch'
import { useSubmit } from '@/utils/submit'
import { enough, isShort } from '@/utils/supply'
import { formatTime } from '@/utils/time'
import SupplyCheck from './SupplyCheck.vue'

/** Shows what happens when the batch goes on to its next stage and does it after a confirmation (FR-04) */
const { roundId, stageEndAt } = defineProps<{
  /** The round to which the next stage belongs */
  roundId: number
  /** When the present stage closes; undefined if it has no time window */
  stageEndAt?: string
}>()
const emit = defineEmits<{ close: []; advanced: [batch: BatchDetails]; conflict: [] }>()

const { submitting, errors, submit } = useSubmit()
const preview = ref<AdvancePreview>()
const reason = ref('')

onMounted(async () => {
  preview.value = await fetchAdvancePreview(roundId)
})

const firstRound = computed(() => preview.value?.currentStage.stage === 'TOPIC_REVIEW')

/** What the change means, apart from the numbers */
const consequence = computed(() => {
  switch (preview.value?.nextStage.stage) {
    case 'FILLING':
      return firstRound.value
        ? '推进后题目发布，学生可以开始填报。题目内容、面向专业和参与名单不能再像现在这样修改。'
        : '推进后未匹配的学生可以开始填报本轮志愿，名额只能调增。'
    case 'PROCESSING_1':
      return '推进后学生不能再提交、撤回志愿或调整顺序，教师开始处理每名学生的第一志愿。'
    case 'CONFIRMING':
      return '推进后教师不能再录取或退回，被录取的学生开始确认。'
    case 'CLOSED':
      return '推进后本轮结算并关闭，志愿不再变化。之后可以发布本轮公示，下一轮开始前可以调减名额。'
    case 'PREF_FILLING':
      return '推进后未匹配的学生可以从还有余量的题目中填报调剂志愿，名额只能调增。'
    case 'PREF_CLOSED':
      return '推进后学生不能再提交、撤回调剂志愿或调整顺序。之后在调剂页面冻结并查看方案。'
    default:
      return '推进后教师开始处理下一志愿序号的申请。'
  }
})

/** Undefined if the present stage is over or has no end */
const early = computed(() =>
  preview.value && stageEndAt && Date.now() < Date.parse(stageEndAt)
    ? `${stageName(preview.value.currentStage)}原定 ${formatTime(stageEndAt)}（北京时间）结束，现在推进会提前结束。`
    : undefined,
)

/** What is ended by the change, with its numbers */
const effects = computed(() => {
  const { topicsToWithdraw, applicationsToReturn, admissionsToCancel } = preview.value!
  return [
    topicsToWithdraw && `${topicsToWithdraw} 道没有通过审核的题目会被撤下。`,
    applicationsToReturn &&
      `${applicationsToReturn} 份教师没有处理的申请会被退回，学生之后仍可以报这些题目。`,
    admissionsToCancel && `${admissionsToCancel} 名学生没有确认的录取会被取消，名额随之释放。`,
  ].filter((effect) => effect !== 0)
})

const supply = computed(() => preview.value?.supply)
/** The first round needs enough places in total; everything else can be confirmed (BR-08) */
const blocked = computed(() => firstRound.value && !!supply.value && !enough(supply.value))
const needsReason = computed(() => !blocked.value && !!supply.value && isShort(supply.value))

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
    :title="preview ? `推进到${stageName(preview.nextStage)}` : '推进'"
    :width="supply?.majors.length ? '760px' : '520px'"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <div v-if="preview" class="content">
      <el-alert v-if="early" type="info" show-icon :closable="false" :title="early" />
      <p>{{ consequence }}</p>
      <ul v-if="effects.length">
        <li v-for="effect in effects" :key="effect">{{ effect }}</li>
      </ul>
      <SupplyCheck v-if="supply" :supply="supply" />
      <el-alert
        v-if="blocked"
        type="warning"
        show-icon
        :closable="false"
        title="名额不足，不能推进。请先调整教师名额、题目容量或题目。"
      />
      <el-form id="advance-form" label-position="top" @submit.prevent="advance">
        <el-form-item
          v-if="needsReason"
          label="名额不足，仍要推进的原因"
          :error="errors.confirmationReason"
        >
          <el-input v-model="reason" type="textarea" maxlength="500" show-word-limit required />
        </el-form-item>
      </el-form>
    </div>
    <template v-if="preview" #footer>
      <el-button :disabled="submitting" @click="emit('close')">取消</el-button>
      <el-button
        type="primary"
        native-type="submit"
        form="advance-form"
        :disabled="blocked"
        :loading="submitting"
      >
        确认推进
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

ul {
  padding-left: 20px;
}
</style>
