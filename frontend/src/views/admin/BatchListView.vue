<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { listBatches, type Batch } from '@/api/batches'
import { deadline, stageText, statusText } from '@/utils/batch'
import { formatTime } from '@/utils/time'

const batches = ref<Batch[]>()

onMounted(async () => {
  batches.value = await listBatches()
})
</script>

<template>
  <h1>批次</h1>
  <el-button type="primary" @click="$router.push({ name: 'batch-new' })">新建批次</el-button>
  <el-table v-if="batches" :data="batches" empty-text="暂无批次">
    <el-table-column label="名称">
      <template #default="{ row }">
        <RouterLink :to="{ name: 'batch', params: { id: row.id } }">{{ row.name }}</RouterLink>
      </template>
    </el-table-column>
    <el-table-column label="状态" :formatter="(batch: Batch) => statusText(batch.status)" />
    <el-table-column
      label="当前阶段"
      :formatter="(batch: Batch) => (batch.currentStage ? stageText(batch.currentStage) : '—')"
    />
    <el-table-column
      label="截止时间"
      :formatter="(batch: Batch) => (batch.stageEndAt ? deadline(batch.stageEndAt) : '—')"
    />
    <el-table-column label="创建时间" :formatter="(batch: Batch) => formatTime(batch.createdAt)" />
  </el-table>
</template>
