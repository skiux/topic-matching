<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  commitAllocation,
  fetchAllocation,
  voidAllocationRun,
  type AllocationOverview,
  type AllocationRun,
} from '@/api/allocations'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import AllocationPlan from '@/components/AllocationPlan.vue'
import BatchHeader from '@/components/BatchHeader.vue'
import FreezeDialog from '@/components/FreezeDialog.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import RunHistory from '@/components/RunHistory.vue'
import SupplyCheck from '@/components/SupplyCheck.vue'
import { confirm, useSubmit } from '@/utils/submit'

/** Freezes the allocation round, shows the plan and commits it or gives it up (FR-05) */
const { id } = defineProps<{ id: number }>()

const { submitting, submit } = useSubmit()
const batch = ref<BatchDetails>()
/** The allocation round is always there and always the last one */
const round = computed(() => batch.value?.rounds.at(-1))
const stage = computed(() => round.value?.stage)
const overview = ref<AllocationOverview>()
/** The run whose plan is shown */
const run = ref<AllocationRun>()
const dialog = ref<'freeze' | 'void'>()

/** Shows the latest run and closes the dialogs, also after a conflict: they are out of date then */
async function load() {
  const details = await fetchBatch(id)
  overview.value = await fetchAllocation(details.rounds.at(-1)!.id)
  batch.value = details
  run.value = overview.value.runs[0]
  dialog.value = undefined
}

onMounted(load)

async function commit() {
  const { id: runId, unassignedCount } = run.value!
  const consequence =
    '提交后录取立即生效，不需要学生或教师确认，也不能撤销，之后只能人工调整。' +
    (unassignedCount ? `未分到题目的 ${unassignedCount} 名学生转为人工兜底。` : '')
  if (!(await confirm(`确定提交方案吗？${consequence}`))) return
  await submit(async () => {
    await commitAllocation(round.value!.id, runId, load)
    await load()
  })
}

async function voidPlan(reason: string) {
  await voidAllocationRun(run.value!.id, reason, load)
  await load()
}
</script>

<template>
  <template v-if="batch && round && overview">
    <BatchHeader :batch="batch" />
    <p v-if="!stage">最后一个双选轮关闭后，在批次设置页面推进到调剂志愿填报。</p>
    <p v-else-if="stage === 'SKIPPED'">没有未匹配的学生，调剂已跳过。</p>
    <p v-else-if="stage === 'COMMITTED'">
      方案已提交，录取已经生效。未分到题目的学生在人工兜底页面处理。
    </p>
    <p v-else-if="stage === 'FROZEN'">
      方案尚未提交。提交或作废之前，名额、题目、录取和参与名单都不能修改。
    </p>
    <p v-else>
      {{ overview.supply.unmatched }} 名未匹配的学生中，{{ overview.studentsWithPreferences }}
      名提交了调剂志愿，没有提交的视为服从随机分配。
    </p>
    <p v-if="stage === 'PREF_FILLING'">填报阶段结束后，可以在这里冻结并生成方案。</p>
    <template v-if="stage === 'PREF_CLOSED'">
      <SupplyCheck :supply="overview.supply" />
      <el-button type="primary" @click="dialog = 'freeze'">冻结并生成方案</el-button>
    </template>

    <template v-if="overview.runs.length > 1">
      <h2>运行记录</h2>
      <el-table :data="overview.runs" row-key="id">
        <el-table-column
          label="冻结"
          width="100"
          :formatter="({ runNo }: AllocationRun) => `第 ${runNo} 次`"
        />
        <el-table-column label="经过">
          <template #default="{ row }"><RunHistory :run="row as AllocationRun" /></template>
        </el-table-column>
        <el-table-column label="方案" width="120">
          <template #default="{ row }">
            <template v-if="row.id === run?.id">正在查看</template>
            <el-button v-else size="small" @click="run = row as AllocationRun">查看方案</el-button>
          </template>
        </el-table-column>
      </el-table>
    </template>

    <template v-if="run">
      <h2>第 {{ run.runNo }} 次冻结的方案</h2>
      <p v-if="run.status === 'PLANNED'">
        <el-button type="primary" :loading="submitting" @click="commit">提交方案</el-button>
        <el-button type="danger" :disabled="submitting" @click="dialog = 'void'">
          作废方案
        </el-button>
      </p>
      <!-- Loaded again after a commit too: administrators can have changed results since then -->
      <AllocationPlan :key="`${run.id} ${run.status}`" :batch-id="id" :run="run" />
    </template>

    <FreezeDialog
      v-if="dialog === 'freeze'"
      :round-id="round.id"
      :supply="overview.supply"
      :reload="load"
      @close="dialog = undefined"
    />
    <ReasonDialog
      v-if="dialog === 'void'"
      title="作废方案"
      :request="voidPlan"
      @close="dialog = undefined"
    >
      <p>作废后可以调增名额，再重新冻结，种子不变。</p>
    </ReasonDialog>
  </template>
</template>
