<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  exportAllocationRun,
  listAllocationDetails,
  verifyAllocationRun,
  type AllocationDetail,
  type AllocationDetailFilter,
  type AllocationRun,
  type AllocationVerification,
} from '@/api/allocations'
import { basisText, MATCH_TYPE_NAMES, missText } from '@/utils/allocation'
import { saveFile } from '@/utils/download'
import { PAGE_SIZE, usePages } from '@/utils/pages'
import { useSubmit } from '@/utils/submit'
import RunHistory from './RunHistory.vue'

/** What an allocation run gives to each student and why, and whether it can be calculated again (NFR-05) */
const { batchId, run } = defineProps<{ batchId: number; run: AllocationRun }>()

const { submitting, submit } = useSubmit()
const verification = ref<AllocationVerification>()

const entered = ref<AllocationDetailFilter>({})
const { page, list, loading, load, search } = usePages(
  (filter: AllocationDetailFilter, page, size) => listAllocationDetails(run.id, filter, page, size),
  () => ({ ...entered.value, keyword: entered.value.keyword?.trim() || undefined }),
)

onMounted(load)

/** The preferences that could not be met, and what followed if none could */
function reasons(detail: AllocationDetail): string[] {
  const misses = detail.preferenceMisses.map(missText)
  switch (detail.matchType) {
    case 'ALLOCATION_RANDOM':
      return [
        ...misses,
        `从 ${detail.candidateCount} 道可选题目中抽中第 ${detail.drawnIndex! + 1} 道`,
      ]
    case 'UNASSIGNED':
      return [...misses, '轮到该生时没有可分配的题目']
    default:
      return misses
  }
}

function verify() {
  return submit(async () => {
    verification.value = await verifyAllocationRun(run.id)
  })
}

function exportRun() {
  return submit(async () => {
    const content = JSON.stringify(await exportAllocationRun(run.id))
    saveFile(`allocation-run-${run.id}.json`, new Blob([content], { type: 'application/json' }))
  })
}
</script>

<template>
  <p>
    调剂池 {{ run.poolSize }} 人：志愿命中 {{ run.preferenceCount }}，随机分配
    {{ run.randomCount }}，未分配 {{ run.unassignedCount }}
  </p>
  <RunHistory :run="run" />
  <el-descriptions class="reproduction" :column="2" border>
    <el-descriptions-item label="种子">{{ run.seed }}</el-descriptions-item>
    <el-descriptions-item label="算法版本">{{ run.algorithmVersion }}</el-descriptions-item>
    <el-descriptions-item label="输入数据的摘要（SHA-256）" :span="2">
      {{ run.inputSha256 }}
    </el-descriptions-item>
    <el-descriptions-item label="完整快照的摘要（SHA-256）" :span="2">
      {{ run.snapshotSha256 }}
    </el-descriptions-item>
  </el-descriptions>
  <p>
    <el-button :disabled="submitting" @click="verify">复核</el-button>
    <el-button :disabled="submitting" @click="exportRun">下载运行记录</el-button>
  </p>
  <div v-if="verification" role="status">
    <p v-if="verification.problem" class="error">复核发现不一致：{{ verification.problem }}</p>
    <template v-else>
      <p>用保存的快照重算，结果与明细逐条一致。</p>
      <p v-if="verification.changed">
        提交后有 {{ verification.changed }} 名学生的结果被人工修改。
      </p>
    </template>
  </div>

  <el-form inline @submit.prevent="search">
    <el-form-item label="结果">
      <el-select v-model="entered.matchType" class="select" clearable placeholder="全部">
        <el-option
          v-for="(name, matchType) in MATCH_TYPE_NAMES"
          :key="matchType"
          :value="matchType"
          :label="name"
        />
      </el-select>
    </el-form-item>
    <el-form-item label="学号、姓名或题目包含">
      <el-input v-model="entered.keyword" autocomplete="off" />
    </el-form-item>
    <el-form-item>
      <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
    </el-form-item>
  </el-form>
  <template v-if="list">
    <el-table :data="list.items" row-key="studentId" empty-text="没有符合条件的学生">
      <el-table-column prop="sequenceNo" label="处理顺序" width="90" />
      <el-table-column prop="studentNo" label="学号" width="120" />
      <el-table-column prop="studentName" label="姓名" width="100" />
      <el-table-column prop="majorName" label="专业" />
      <el-table-column label="结果" width="180">
        <template #default="{ row }">
          {{ basisText(row as AllocationDetail) }}
          <div v-if="row.changed">
            <RouterLink
              :to="{
                name: 'batch-logs',
                params: { id: batchId },
                query: { studentNo: row.studentNo },
              }"
            >
              已被人工修改
            </RouterLink>
          </div>
        </template>
      </el-table-column>
      <el-table-column
        label="题目"
        min-width="160"
        :formatter="({ topicTitle }: AllocationDetail) => topicTitle ?? '—'"
      />
      <el-table-column
        label="指导教师"
        width="100"
        :formatter="({ teacherName }: AllocationDetail) => teacherName ?? '—'"
      />
      <el-table-column label="依据" min-width="220">
        <template #default="{ row }">
          <div v-for="reason in reasons(row as AllocationDetail)" :key="reason">{{ reason }}</div>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      v-model:current-page="page"
      class="pages"
      layout="total, prev, pager, next"
      :page-size="PAGE_SIZE"
      :total="list.total"
      :disabled="loading"
      @current-change="load"
    />
  </template>
</template>

<style scoped>
.reproduction {
  margin: 16px 0;
}

.error {
  color: var(--el-color-danger);
}

.select {
  width: 200px;
}

.pages {
  margin-top: 16px;
}
</style>
