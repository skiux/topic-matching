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
import BatchProgress from '@/components/BatchProgress.vue'
import ExtendStageDialog from '@/components/ExtendStageDialog.vue'
import PageSection from '@/components/PageSection.vue'
import RoundFields from '@/components/RoundFields.vue'
import StageTable from '@/components/StageTable.vue'
import { roundFrozen, settingsOf } from '@/utils/batch'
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

/** Once the last round has begun, no round and no time window can be changed any more */
const fixed = computed(() => !!batch.value && !!roundFrozen(batch.value, batch.value.rounds.at(-1)))

function same(a: unknown, b: unknown) {
  return JSON.stringify(a) === JSON.stringify(b)
}

function save(request: UpdateRoundsRequest) {
  return submit(async () => show(await updateRounds(id, request, load)))
}

/** The time window of the present stage; undefined if it has none */
const present = computed(() => {
  const current = batch.value?.currentStage
  return current ? findWindow(current.stage, current.roundNo) : undefined
})
/** After the filling stage of the allocation round, the batch goes on from other pages */
const otherPage = computed(() => {
  switch (batch.value?.currentStage?.stage) {
    case 'PREF_CLOSED':
    case 'FROZEN':
      return {
        name: 'batch-allocation',
        text: '调剂志愿填报已结束，在调剂页面冻结、查看方案并提交',
      }
    case 'COMMITTED':
    case 'SKIPPED':
      return { name: 'batch-fallback', text: '调剂已结束，在人工兜底页面处理剩余的学生' }
    default:
      return undefined
  }
})
/** The round to which the next stage belongs; undefined if the administrator cannot go on here */
const nextRound = computed(() =>
  batch.value?.currentStage && !otherPage.value
    ? batch.value.rounds.find(({ status }) => status !== 'CLOSED')
    : undefined,
)

function findWindow(stage: string, roundNo?: number | null) {
  return batch.value?.stages.find((window) => window.stage === stage && window.roundNo === roundNo)
}

/** Next to the buttons */
const hint = computed(() => {
  if (settingsChanged.value || stagesChanged.value) return '有未保存的修改，请先保存或放弃'
  if (batch.value?.status === 'DRAFT') return '启动前请检查下面的轮次设置和时间窗'
  return present.value ? '确认前会显示推进的影响' : '当前阶段没有截止时间，确认前会显示推进的影响'
})

const windowsHint = computed(() => {
  if (settingsChanged.value) {
    return '轮次设置有未保存的修改，保存后时间窗可能重新生成；请先保存或放弃'
  }
  return batch.value?.status === 'IN_PROGRESS' ? '阶段开始后不能再修改它的时间窗。' : undefined
})

const dialog = ref<'advance' | 'extend'>()

function changed(data: BatchDetails) {
  dialog.value = undefined
  show(data)
}

/** What the dialog shows is out of date; the reason is shown as a message */
function reloadAfterConflict() {
  dialog.value = undefined
  return load()
}

async function start() {
  const review = findWindow('TOPIC_REVIEW', null)!
  const [startAt, endAt] = [formatTime(review.startAt), formatTime(review.endAt)]
  const early = Date.now() < Date.parse(review.startAt)
  const period = early
    ? `原定 ${startAt} 开始，现在提前开始，${endAt} 截止`
    : `${startAt} 至 ${endAt}`
  const text = `启动后批次进入出题与审核期（${period}），这个阶段的时间窗不能再修改。确定启动吗？`
  if (await confirm(text)) await submit(async () => show(await startBatch(id, load)))
}
</script>

<template>
  <template v-if="batch && settings">
    <BatchHeader :batch="batch" />

    <PageSection title="进度与下一步">
      <BatchProgress :batch="batch" />
      <p v-if="otherPage">
        <RouterLink :to="{ name: otherPage.name, params: { id } }">{{ otherPage.text }}</RouterLink>
      </p>
      <p v-else-if="batch.status === 'CLOSED'" class="hint">批次已结束，不能再修改</p>
      <div v-else class="buttons">
        <el-button
          v-if="batch.status === 'DRAFT'"
          type="primary"
          :disabled="settingsChanged || stagesChanged"
          :loading="submitting"
          @click="start"
        >
          启动批次
        </el-button>
        <template v-else-if="nextRound">
          <el-button
            type="primary"
            :disabled="settingsChanged || stagesChanged"
            @click="dialog = 'advance'"
          >
            推进到下一阶段
          </el-button>
          <el-button
            v-if="present"
            :disabled="settingsChanged || stagesChanged"
            @click="dialog = 'extend'"
          >
            延长当前阶段
          </el-button>
        </template>
        <span class="hint">{{ hint }}</span>
      </div>
    </PageSection>

    <PageSection title="轮次设置">
      <el-form label-position="top" :disabled="stagesChanged" @submit.prevent="save(settings)">
        <RoundFields v-model="settings" :batch="batch" :errors="errors" />
        <div v-if="!fixed" class="buttons">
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
          <span v-if="stagesChanged" class="hint">时间窗有未保存的修改，请先保存或放弃</span>
        </div>
      </el-form>
    </PageSection>

    <PageSection title="时间窗（北京时间）" :hint="windowsHint">
      <el-form :disabled="settingsChanged" @submit.prevent="save({ ...settingsOf(batch), stages })">
        <StageTable v-model="stages" :batch="batch" :errors="errors" />
        <div v-if="!fixed" class="buttons">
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
        </div>
      </el-form>
    </PageSection>

    <AdvanceDialog
      v-if="dialog === 'advance' && nextRound"
      :round-id="nextRound.id"
      :stage-end-at="present?.endAt"
      @close="dialog = undefined"
      @advanced="changed"
      @conflict="reloadAfterConflict"
    />
    <ExtendStageDialog
      v-if="dialog === 'extend' && present"
      :batch-id="id"
      :window="present"
      @close="dialog = undefined"
      @extended="changed"
      @conflict="reloadAfterConflict"
    />
  </template>
</template>

<style scoped>
.buttons {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
}

.buttons .el-button {
  margin: 0;
}

form .buttons {
  margin-top: 16px;
}
</style>
