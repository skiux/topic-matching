<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { listOperationLogs, type OperationLog, type OperationLogPage } from '@/api/operationLogs'
import BatchHeader from '@/components/BatchHeader.vue'
import { ACTION_NAMES, changesOf, exactTime, reasonText } from '@/utils/operationLog'
import { PAGE_SIZE } from '@/utils/pages'

/** The history of the batch or of one student or topic in it (BR-14); the conditions are in the address */
const { id, studentNo, topicId, page } = defineProps<{
  id: number
  studentNo: string
  topicId?: number
  page: number
}>()

/** Longer texts, such as all time windows, are folded */
const MAX_LENGTH = 100

const router = useRouter()
const batch = ref<BatchDetails>()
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
  ;[batch.value] = await Promise.all([fetchBatch(id), load()])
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

    <p class="hint">按变更发生的先后排列，时间均为北京时间。</p>
    <el-table :data="logs.items" row-key="id" empty-text="没有符合条件的记录">
      <el-table-column
        label="时间"
        width="165"
        :formatter="(log: OperationLog) => exactTime(log.createdAt)"
      />
      <el-table-column
        label="操作者"
        width="110"
        :formatter="(log: OperationLog) => log.actor ?? '系统'"
      />
      <el-table-column
        label="操作"
        width="140"
        :formatter="(log: OperationLog) => ACTION_NAMES[log.action]"
      />
      <el-table-column prop="roundNo" label="轮次" width="60" />
      <el-table-column label="学生" width="140">
        <template #default="{ row }">{{ row.studentNo }} {{ row.studentName }}</template>
      </el-table-column>
      <el-table-column label="题目" min-width="130">
        <template #default="{ row }">
          <RouterLink v-if="row.topicId" :to="{ name: 'topic', params: { id: row.topicId } }">
            {{ row.topicTitle }}
          </RouterLink>
        </template>
      </el-table-column>
      <el-table-column label="变更" min-width="260">
        <template #default="{ row }">
          <div class="hint">{{ row.entityType }} {{ row.entityId }} {{ row.entityName }}</div>
          <template v-for="{ key, text } in changesOf(row as OperationLog)" :key="key">
            <details v-if="text.length > MAX_LENGTH">
              <summary>{{ key }}</summary>
              <div class="text">{{ text }}</div>
            </details>
            <div v-else>{{ key }}: {{ text }}</div>
          </template>
        </template>
      </el-table-column>
      <el-table-column label="原因" min-width="120">
        <template #default="{ row }">
          <span class="text">{{ reasonText(row as OperationLog) }}</span>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      class="pages"
      layout="total, prev, pager, next"
      :current-page="page"
      :page-size="PAGE_SIZE"
      :total="logs.total"
      @update:current-page="show({ page: $event })"
    />
  </template>
</template>

<style scoped>
.all {
  margin-left: 12px;
}

.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.text {
  white-space: pre-wrap;
}

details .text {
  max-height: 300px;
  overflow: auto;
}

.pages {
  margin-top: 16px;
}
</style>
