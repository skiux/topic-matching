<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { listBatches, type Batch } from '@/api/batches'
import PageSection from '@/components/PageSection.vue'
import StatusTag from '@/components/StatusTag.vue'
import { stageName } from '@/utils/batch'
import { BATCH_STATUSES } from '@/utils/status'
import { formatTime } from '@/utils/time'

const batches = ref<Batch[]>()

/** See deadline() in utils/batch */
const over = ({ stageEndAt }: Batch) => !!stageEndAt && Date.parse(stageEndAt) <= Date.now()

onMounted(async () => {
  batches.value = await listBatches()
})
</script>

<template>
  <div class="head">
    <h1>批次</h1>
    <el-button type="primary" @click="$router.push({ name: 'batch-new' })">新建批次</el-button>
  </div>
  <PageSection v-if="batches" hint="时间均为北京时间。">
    <el-table :data="batches" empty-text="暂无批次">
      <el-table-column label="名称" min-width="150">
        <template #default="{ row }">
          <RouterLink :to="{ name: 'batch', params: { id: row.id } }">{{ row.name }}</RouterLink>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="84">
        <template #default="{ row }">
          <StatusTag :status="BATCH_STATUSES[(row as Batch).status]" :code="row.status" />
        </template>
      </el-table-column>
      <el-table-column
        label="当前阶段"
        min-width="105"
        :formatter="(batch: Batch) => (batch.currentStage ? stageName(batch.currentStage) : '—')"
      />
      <el-table-column label="截止时间" width="140">
        <template #default="{ row }">
          {{ row.stageEndAt ? formatTime(row.stageEndAt) : '—' }}
          <div v-if="over(row as Batch)" class="hint">已截止，等待推进</div>
        </template>
      </el-table-column>
      <el-table-column
        label="创建时间"
        width="140"
        :formatter="(batch: Batch) => formatTime(batch.createdAt)"
      />
    </el-table>
  </PageSection>
</template>

<style scoped>
.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
