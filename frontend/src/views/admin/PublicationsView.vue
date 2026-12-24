<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import { ElMessage } from 'element-plus'
import { closeBatch, fetchBatch, type BatchDetails, type Round } from '@/api/batches'
import { listParticipants } from '@/api/participants'
import { exportResults, publishFinal, publishRound } from '@/api/publications'
import BatchHeader from '@/components/BatchHeader.vue'
import PublicationReader from '@/components/PublicationReader.vue'
import { saveFile } from '@/utils/download'
import { confirm, useSubmit } from '@/utils/submit'

const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()
const batch = ref<BatchDetails>()
/** How many students still have to be assigned by hand */
const remaining = ref(0)
const reader = useTemplateRef('reader')

async function load() {
  const [details, { total }] = await Promise.all([
    fetchBatch(id),
    listParticipants(id, { matchStatus: 'MANUAL' }, 1, 1),
    // The reader appears with the batch and then loads its data itself
    reader.value?.load(),
  ])
  batch.value = details
  remaining.value = total
}

onMounted(load)

const closed = computed(() => batch.value?.status === 'CLOSED')
const rounds = computed(() => batch.value?.rounds.filter(({ type }) => type === 'DUAL_SELECTION'))
const allocated = computed(() =>
  batch.value?.rounds.some(({ type, status }) => type === 'ALLOCATION' && status === 'CLOSED'),
)
const settled = computed(() => allocated.value && !remaining.value)
/** The server also checks whether an admission has changed since the last final publication */
const closable = computed(
  () => settled.value && reader.value?.publications?.some(({ roundNo }) => roundNo === null),
)

/** Why the results of a round cannot be published at present */
function refusal({ status }: Round): string | undefined {
  if (closed.value) return '批次已结束，不能再发布'
  return status === 'CLOSED' ? undefined : '结算后可以发布'
}

/** @param round undefined for the final results */
async function publish(round?: Round) {
  const name = round ? `第 ${round.roundNo} 轮公示` : '最终公示'
  const text = `公示对本批次的全部学生和教师可见，发布后不能撤回，之后的修改只能发布新版本。确定发布${name}吗？`
  if (!(await confirm(text))) return
  await submit(async () => {
    const before = reader.value?.publications
    const { publication } = await (round ? publishRound(round.id, load) : publishFinal(id, load))
    if (before?.some((other) => other.id === publication.id)) {
      ElMessage.info(`${name}的结果没有变化，没有产生新版本`)
    }
    await reader.value?.load(publication.id)
  })
}

function download() {
  return submit(async () => saveFile(`results-${id}.xlsx`, await exportResults(id)))
}

async function close() {
  const text = '结束后本批次不能再修改，公示、导出和流水仍可以查询。确定结束批次吗？'
  if (!(await confirm(text))) return
  await submit(async () => {
    batch.value = await closeBatch(id, load)
  })
}
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <p v-for="round in rounds" :key="round.id">
      <el-button type="primary" :disabled="submitting || !!refusal(round)" @click="publish(round)">
        发布第 {{ round.roundNo }} 轮公示
      </el-button>
      <span class="reason">{{ refusal(round) }}</span>
    </p>

    <h2>最终结果</h2>
    <p>
      <el-button type="primary" :disabled="submitting || closed || !settled" @click="publish()">
        发布最终公示
      </el-button>
      <span v-if="closed" class="reason">批次已结束，不能再发布</span>
      <span v-else-if="!allocated" class="reason">调剂结束后可以发布</span>
      <span v-else-if="remaining" class="reason">
        还有 {{ remaining }} 名学生待指派，在<RouterLink
          :to="{ name: 'batch-fallback', params: { id } }"
          >人工兜底页面</RouterLink
        >处理后可以发布
      </span>
    </p>
    <p>
      <el-button :disabled="submitting || !allocated" @click="download">导出结果</el-button>
      <span v-if="!allocated" class="reason">调剂结束后可以导出</span>
    </p>
    <p>
      <el-button type="danger" :disabled="submitting || closed || !closable" @click="close">
        结束批次
      </el-button>
      <span v-if="closed" class="reason">批次已结束</span>
      <span v-else-if="!closable" class="reason">发布最终公示后可以结束</span>
    </p>

    <h2>已发布的公示</h2>
    <PublicationReader ref="reader" :batch-id="id" />
  </template>
</template>

<style scoped>
.reason {
  margin-left: 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
