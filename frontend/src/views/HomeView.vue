<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { listBatches, type Batch } from '@/api/batches'
import { formatTime } from '@/utils/time'

const batches = ref<Batch[]>()

onMounted(async () => {
  batches.value = await listBatches()
})
</script>

<template>
  <main class="home">
    <h1>批次</h1>
    <el-table v-if="batches" :data="batches" empty-text="暂无批次">
      <el-table-column prop="name" label="名称" />
      <el-table-column
        label="创建时间"
        :formatter="(batch: Batch) => formatTime(batch.createdAt)"
      />
    </el-table>
  </main>
</template>

<style scoped>
.home {
  padding: 24px;
}

h1 {
  margin: 0 0 16px;
  font-size: 20px;
}
</style>
