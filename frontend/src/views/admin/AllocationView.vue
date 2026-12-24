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
import PageSection from '@/components/PageSection.vue'
import ReasonDialog from '@/components/ReasonDialog.vue'
import RunHistory from '@/components/RunHistory.vue'
import StatList from '@/components/StatList.vue'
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

/** What there is to know or to do at present */
const situation = computed((): { title: string; type: 'info' | 'warning'; text: string } => {
  switch (stage.value) {
    case 'PREF_FILLING':
      return {
        title: '调剂志愿填报',
        type: 'info',
        text: '填报阶段结束后，可以在这里冻结并生成方案。',
      }
    case 'PREF_CLOSED':
      return {
        title: '等待冻结',
        type: 'warning',
        text: '填报已经结束。核对名额后冻结，系统随即算出方案。',
      }
    case 'FROZEN':
      return {
        title: '方案待处理',
        type: 'warning',
        text: '方案尚未提交。提交或作废之前，名额、题目、录取和参与名单都不能修改。',
      }
    case 'COMMITTED':
      return {
        title: '调剂已完成',
        type: 'info',
        text:
          '方案已提交，录取已经生效。' +
          (batch.value?.status === 'CLOSED' ? '' : '未分到题目的学生在人工兜底页面处理。'),
      }
    case 'SKIPPED':
      return { title: '调剂已跳过', type: 'info', text: '没有未匹配的学生，调剂已跳过。' }
    default:
      return {
        title: '调剂还没有开始',
        type: 'info',
        text: '最后一个双选轮关闭后，在批次设置页面推进到调剂志愿填报。',
      }
  }
})
/** Before the round is frozen */
const preferences = computed(() => {
  const { supply, studentsWithPreferences } = overview.value!
  const items = [
    { label: '已提交调剂志愿', value: studentsWithPreferences },
    { label: '没有提交', value: supply.unmatched - studentsWithPreferences },
  ]
  // Later SupplyCheck shows how many students are unmatched
  return stage.value === 'PREF_FILLING'
    ? [{ label: '未匹配的学生', value: supply.unmatched }, ...items]
    : items
})

/** Shows the latest run and closes the dialogs, also after a conflict: they are out of date then */
async function load() {
  const details = await fetchBatch(id)
  overview.value = await fetchAllocation(details.rounds.at(-1)!.id)
  batch.value = details
  run.value = overview.value.runs[0]
  dialog.value = undefined
}

onMounted(load)

/** The list of the runs is below the plan */
function show(other: AllocationRun) {
  run.value = other
  window.scrollTo(0, 0)
}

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
    <PageSection :title="situation.title">
      <template #actions>
        <el-button v-if="stage === 'PREF_CLOSED'" type="primary" @click="dialog = 'freeze'">
          冻结并生成方案
        </el-button>
        <template v-if="run?.status === 'PLANNED'">
          <el-button type="danger" plain :disabled="submitting" @click="dialog = 'void'">
            作废方案
          </el-button>
          <el-button type="primary" :loading="submitting" @click="commit">提交方案</el-button>
        </template>
      </template>
      <el-alert :type="situation.type" show-icon :closable="false" :title="situation.text" />
      <p v-if="stage === 'FROZEN' && run?.status !== 'PLANNED'" class="hint">
        正在查看已作废的方案，回到最近一次冻结的方案后才能提交或作废。
      </p>
      <template v-if="stage === 'PREF_FILLING' || stage === 'PREF_CLOSED'">
        <StatList :items="preferences" />
        <p class="hint">没有提交调剂志愿的学生视为服从随机分配。</p>
      </template>
      <SupplyCheck v-if="stage === 'PREF_CLOSED'" :supply="overview.supply" />
    </PageSection>

    <!-- Loaded again after a commit too: administrators can have changed results since then -->
    <AllocationPlan v-if="run" :key="`${run.id} ${run.status}`" :batch-id="id" :run="run" />

    <PageSection v-if="overview.runs.length > 1" title="运行记录">
      <el-table :data="overview.runs" row-key="id">
        <el-table-column
          label="冻结"
          width="80"
          :formatter="({ runNo }: AllocationRun) => `第 ${runNo} 次`"
        />
        <el-table-column label="经过" min-width="360">
          <template #default="{ row }"><RunHistory :run="row as AllocationRun" /></template>
        </el-table-column>
        <el-table-column label="方案" width="100" fixed="right">
          <template #default="{ row }">
            <span v-if="row.id === run?.id" class="hint">正在查看</span>
            <el-button v-else link type="primary" size="small" @click="show(row as AllocationRun)">
              查看方案
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </PageSection>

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
      danger="确认作废"
      :request="voidPlan"
      @close="dialog = undefined"
    >
      <p>作废后可以调增名额，再重新冻结，种子不变。</p>
    </ReasonDialog>
  </template>
</template>
