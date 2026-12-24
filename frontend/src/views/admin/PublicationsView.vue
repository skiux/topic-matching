<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import { ElMessage } from 'element-plus'
import { closeBatch, fetchBatch, type BatchDetails, type Round } from '@/api/batches'
import { listParticipants } from '@/api/participants'
import { exportResults, publishFinal, publishRound } from '@/api/publications'
import BatchHeader from '@/components/BatchHeader.vue'
import PageSection from '@/components/PageSection.vue'
import PublicationReader from '@/components/PublicationReader.vue'
import StatusTag from '@/components/StatusTag.vue'
import { saveFile } from '@/utils/download'
import type { Status } from '@/utils/status'
import { confirm, useSubmit } from '@/utils/submit'
import { formatTime } from '@/utils/time'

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
const allocated = computed(() =>
  batch.value?.rounds.some(({ type, status }) => type === 'ALLOCATION' && status === 'CLOSED'),
)
const settled = computed(() => allocated.value && !remaining.value)

/** What has been published or can be: the results of each dual selection round and the final ones */
const rows = computed(() => {
  const publications = reader.value?.publications
  const rounds = batch.value!.rounds.filter(({ type }) => type === 'DUAL_SELECTION')
  return [...rounds, undefined].map((round) => {
    const ready = round ? round.status === 'CLOSED' : settled.value
    // The latest comes first
    const latest = publications?.find(({ roundNo }) => roundNo === (round?.roundNo ?? null))
    return {
      round,
      name: round ? `第 ${round.roundNo} 轮双选` : '最终结果',
      // Not known until they are loaded
      status: publications && statusOf(!!latest, !!ready && !closed.value),
      version: latest ? `第 ${latest.versionNo} 版` : '—',
      publishedAt: latest ? formatTime(latest.publishedAt) : '—',
      publishable: ready && !closed.value,
      action: latest ? '发布新版本' : `发布${round ? `第 ${round.roundNo} 轮` : '最终'}公示`,
    }
  })
})
type Row = (typeof rows.value)[number]

function statusOf(published: boolean, publishable: boolean): Status {
  if (published) return { text: '已发布', tone: 'success' }
  return publishable ? { text: '待发布', tone: 'warning' } : { text: '未发布', tone: 'info' }
}

const finalPublished = computed(() =>
  reader.value?.publications?.some(({ roundNo }) => roundNo === null),
)
/** The server also checks whether an admission has changed since the last final publication */
const closable = computed(() => settled.value && finalPublished.value)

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
  if (!(await confirm(text, true))) return
  await submit(async () => {
    batch.value = await closeBatch(id, load)
  })
}
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
    <el-alert
      v-if="closed"
      type="info"
      show-icon
      :closable="false"
      title="批次已结束，不能再发布。公示、导出和流水仍可以查询。"
    />

    <PageSection title="公示" hint="公示对本批次的全部学生和教师可见，之后的修改只能发布新版本。">
      <el-table :data="rows" row-key="name">
        <el-table-column prop="name" label="结果" min-width="106" />
        <el-table-column label="状态" width="84">
          <template #default="{ row }"
            ><StatusTag v-if="row.status" :status="(row as Row).status!"
          /></template>
        </el-table-column>
        <el-table-column prop="version" label="最新版本" width="88" />
        <el-table-column prop="publishedAt" label="发布时间（北京时间）" min-width="168" />
        <el-table-column label="操作" min-width="172">
          <template #default="{ row }">
            <!-- One element: the table would also render the parts of several ones out of sight -->
            <div>
              <el-button
                v-if="row.publishable"
                link
                type="primary"
                size="small"
                :disabled="submitting"
                @click="publish(row.round)"
              >
                {{ row.action }}
              </el-button>
              <span v-else-if="row.round && !closed" class="hint">结算后可以发布</span>
              <template v-if="!row.round">
                <span v-if="!allocated" class="hint">调剂结束后可以发布和导出</span>
                <el-button
                  v-else
                  link
                  type="primary"
                  size="small"
                  :disabled="submitting"
                  @click="download"
                >
                  导出结果
                </el-button>
                <p v-if="remaining && allocated" class="hint">
                  还有 {{ remaining }} 名学生待指派，在<RouterLink
                    :to="{ name: 'batch-fallback', params: { id } }"
                    >人工兜底页面</RouterLink
                  >处理后可以发布
                </p>
              </template>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </PageSection>

    <PageSection
      v-if="!closed"
      title="结束"
      :hint="
        closable
          ? '结束后本批次不能再修改，公示、导出和流水仍可以查询。'
          : finalPublished
            ? '处理待指派的学生并发布新的最终公示后可以结束批次。'
            : '发布最终公示后可以结束批次。'
      "
    >
      <template v-if="closable" #actions>
        <el-button type="danger" plain :disabled="submitting" @click="close">结束批次</el-button>
      </template>
    </PageSection>

    <PageSection title="已发布的公示">
      <PublicationReader ref="reader" :batch-id="id" />
    </PageSection>
  </template>
</template>
