<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  fetchBatch,
  startBatch,
  updateRounds,
  type BatchDetails,
  type StageWindow,
  type UpdateRoundsRequest,
} from '@/api/batches'
import BatchHeader from '@/components/BatchHeader.vue'
import AdvanceDialog from '@/components/AdvanceDialog.vue'
import RoundFields from '@/components/RoundFields.vue'
import StageTable from '@/components/StageTable.vue'
import { settingsOf, stageText, statusText } from '@/utils/batch'
import { confirm, useSubmit } from '@/utils/submit'
import { formatTime } from '@/utils/time'

const { id } = defineProps<{ id: number }>()

const { submitting, errors, submit } = useSubmit()

/** As stored on the server */
const batch = ref<BatchDetails>()
/** What is being edited */
const settings = ref<UpdateRoundsRequest>()
const stages = ref<StageWindow[]>([])

function show(data: BatchDetails) {
  batch.value = data
  settings.value = settingsOf(data)
  stages.value = data.stages.map((window) => ({ ...window }))
  errors.value = {}
}

async function load() {
  show(await fetchBatch(id))
}

onMounted(load)

// The time windows have to fit the saved rounds and the server may generate them again when the
// rounds change, so only one of the two can be edited at a time (api.md, section 2.5)
const settingsChanged = computed(
  () => !!batch.value && !same(settings.value, settingsOf(batch.value)),
)
const stagesChanged = computed(() => !!batch.value && !same(stages.value, batch.value.stages))

function same(a: unknown, b: unknown) {
  return JSON.stringify(a) === JSON.stringify(b)
}

function save(request: UpdateRoundsRequest) {
  return submit(async () => show(await updateRounds(id, request, load)))
}

const currentStage = computed(() => {
  const current = batch.value?.currentStage
  if (!current) return undefined
  const window = findWindow(current.stage, current.roundNo)
  return `${stageText(current)}，${window ? `${formatTime(window.endAt)} 截止` : '没有截止时间'}`
})

function findWindow(stage: string, roundNo?: number | null) {
  return batch.value?.stages.find((window) => window.stage === stage && window.roundNo === roundNo)
}

const advancing = ref(false)

function advanced(data: BatchDetails) {
  advancing.value = false
  show(data)
}

/** The preview is out of date; the reason is shown as a message */
function reloadAfterConflict() {
  advancing.value = false
  return load()
}

async function start() {
  const review = findWindow('TOPIC_REVIEW', null)
  const period = review && `（${formatTime(review.startAt)} 至 ${formatTime(review.endAt)}）`
  const text = `启动后批次进入出题与审核期${period ?? ''}，这个阶段的时间窗不能再修改。确定启动吗？`
  if (await confirm(text)) await submit(async () => show(await startBatch(id, load)))
}
</script>

<template>
  <template v-if="batch && settings">
    <BatchHeader :batch="batch" />
    <p>状态：{{ statusText(batch.status) }}</p>
    <p v-if="currentStage">当前阶段：{{ currentStage }}</p>
    <p v-if="batch.status === 'DRAFT' || batch.currentStage?.stage === 'TOPIC_REVIEW'">
      <el-button
        v-if="batch.status === 'DRAFT'"
        type="primary"
        :disabled="settingsChanged || stagesChanged"
        :loading="submitting"
        @click="start"
      >
        启动批次
      </el-button>
      <el-button
        v-else
        type="primary"
        :disabled="settingsChanged || stagesChanged"
        @click="advancing = true"
      >
        推进到第一轮填报
      </el-button>
      <span v-if="settingsChanged || stagesChanged" class="reason">
        有未保存的修改，请先保存或放弃
      </span>
    </p>

    <AdvanceDialog
      v-if="advancing"
      :round-id="batch.rounds[0]!.id"
      :review-end-at="findWindow('TOPIC_REVIEW', null)?.endAt"
      @close="advancing = false"
      @advanced="advanced"
      @conflict="reloadAfterConflict"
    />

    <h2>轮次设置</h2>
    <p v-if="stagesChanged" class="reason">时间窗有未保存的修改，请先保存或放弃</p>
    <el-form label-width="240px" :disabled="stagesChanged" @submit.prevent="save(settings)">
      <RoundFields v-model="settings" :batch="batch" :errors="errors" />
      <template v-if="batch.status !== 'CLOSED'">
        <el-button
          type="primary"
          native-type="submit"
          :disabled="!settingsChanged"
          :loading="submitting"
        >
          保存轮次设置
        </el-button>
        <el-button :disabled="!settingsChanged || submitting" @click="show(batch)">
          放弃修改
        </el-button>
      </template>
    </el-form>

    <h2>时间窗（北京时间）</h2>
    <p v-if="settingsChanged" class="reason">
      轮次设置有未保存的修改，保存后时间窗可能重新生成；请先保存或放弃
    </p>
    <el-form :disabled="settingsChanged" @submit.prevent="save({ ...settingsOf(batch), stages })">
      <StageTable v-model="stages" :batch="batch" :errors="errors" />
      <template v-if="batch.status !== 'CLOSED'">
        <el-button
          type="primary"
          native-type="submit"
          :disabled="!stagesChanged"
          :loading="submitting"
        >
          保存时间窗
        </el-button>
        <el-button :disabled="!stagesChanged || submitting" @click="show(batch)">
          放弃修改
        </el-button>
      </template>
    </el-form>
  </template>
</template>

<style scoped>
.reason {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

span.reason {
  margin-left: 12px;
}
</style>
