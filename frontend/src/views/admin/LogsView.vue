<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { listMajors, type Major } from '@/api/majors'
import { listOperationLogs, type OperationLog, type OperationLogPage } from '@/api/operationLogs'
import BatchHeader from '@/components/BatchHeader.vue'
import PageSection from '@/components/PageSection.vue'
import { actionName, changesOf, entityText, exactTime, reasonText } from '@/utils/operationLog'
import { PAGE_SIZE } from '@/utils/pages'

/** The history of the batch or of one student or topic in it (BR-14); the conditions are in the address */
const { id, studentNo, topicId, page } = defineProps<{
  id: number
  studentNo: string
  topicId?: number
  page: number
}>()

/** Folded are longer texts, such as digests, and those with several lines, such as time windows */
const MAX_LENGTH = 60
const isLong = (text: string) => text.length > MAX_LENGTH || text.includes('\n')

const router = useRouter()
const batch = ref<BatchDetails>()
const majors = ref<Major[]>([])
const logs = ref<OperationLogPage>()

let latest = 0
async function load() {
  const request = ++latest
  const filter = { batchId: id, studentNo: studentNo || undefined, topicId }
  const loaded = await listOperationLogs(filter, page, PAGE_SIZE)
  // A slow answer for earlier conditions must not replace that for the present ones
  if (request === latest) logs.value = loaded
}

onMounted(async () => {
  ;[batch.value, majors.value] = await Promise.all([fetchBatch(id), listMajors(), load()])
})
watch([() => studentNo, () => topicId, () => page], load)

/** What is being entered */
const entered = ref(studentNo)
watch(
  () => studentNo,
  (value) => (entered.value = value),
)

/** Changed conditions lead to the first page */
function show(changes: { studentNo?: string; topicId?: number; page?: number }) {
  const next = { studentNo, topicId, page: 1, ...changes }
  return router.push({
    query: {
      studentNo: next.studentNo || undefined,
      topicId: next.topicId,
      page: next.page > 1 ? next.page : undefined,
    },
  })
}
</script>

<template>
  <template v-if="batch && logs">
    <BatchHeader :batch="batch" />
    <PageSection title="流水" hint="按变更发生的先后排列，时间均为北京时间。">
      <el-form inline @submit.prevent="show({ studentNo: entered.trim() })">
        <el-form-item v-if="topicId" label="题目">
          {{ logs.items[0]?.topicTitle ?? `编号 ${topicId}` }}
          <el-button link type="primary" class="all" @click="show({ topicId: undefined })">
            不限题目
          </el-button>
        </el-form-item>
        <el-form-item label="学号">
          <el-input v-model="entered" autocomplete="off" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="logs.items" row-key="id" empty-text="没有符合条件的记录">
        <el-table-column
          label="时间"
          width="105"
          :formatter="(log: OperationLog) => exactTime(log.createdAt)"
        />
        <el-table-column
          label="操作者"
          width="92"
          :formatter="(log: OperationLog) => log.actor ?? '系统'"
        />
        <el-table-column
          label="操作"
          width="120"
          :formatter="(log: OperationLog) => actionName(log.action)"
        />
        <el-table-column prop="roundNo" label="轮次" width="60" />
        <el-table-column label="学生" width="95">
          <template #default="{ row }">{{ row.studentNo }} {{ row.studentName }}</template>
        </el-table-column>
        <el-table-column label="题目" min-width="150">
          <template #default="{ row }">
            <RouterLink v-if="row.topicId" :to="{ name: 'topic', params: { id: row.topicId } }">
              {{ row.topicTitle }}
            </RouterLink>
          </template>
        </el-table-column>
        <el-table-column label="变更" min-width="220" class-name="changes">
          <template #default="{ row }">
            <div class="hint">{{ entityText(row as OperationLog) }}</div>
            <template v-for="{ name, text } in changesOf(row as OperationLog, majors)" :key="name">
              <details v-if="isLong(text)">
                <summary>{{ name }}</summary>
                <div class="text">{{ text }}</div>
              </details>
              <div v-else>{{ name }}：{{ text }}</div>
            </template>
          </template>
        </el-table-column>
        <el-table-column label="原因" min-width="125">
          <template #default="{ row }">
            <span class="text">{{ reasonText(row as OperationLog) }}</span>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        layout="total, prev, pager, next"
        :current-page="page"
        :page-size="PAGE_SIZE"
        :total="logs.total"
        @update:current-page="show({ page: $event })"
      />
    </PageSection>
  </template>
</template>

<style scoped>
.all {
  margin-left: 12px;
}

/* Side by side, so that most entries take two lines */
:deep(.changes .cell) {
  display: flex;
  flex-wrap: wrap;
  gap: 0 20px;
}

.changes .hint,
details[open] {
  flex-basis: 100%;
}

summary {
  color: var(--el-color-primary);
  cursor: pointer;
}

details .text {
  max-height: 300px;
  overflow: auto;
}
</style>
