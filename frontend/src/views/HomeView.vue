<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { listBatches, type Batch } from '@/api/batches'
import { useAuthStore } from '@/stores/auth'
import { presentStage } from '@/utils/batch'
import { formatTime } from '@/utils/time'

const auth = useAuthStore()
const isTeacher = computed(() => auth.user?.role === 'TEACHER')
const batches = ref<Batch[]>()

onMounted(async () => {
  batches.value = await listBatches()
})
</script>

<template>
  <h1>批次</h1>
  <el-table v-if="batches" :data="batches">
    <template #empty>
      暂无批次。{{
        isTeacher
          ? '管理员在批次中为您分配名额后，批次会显示在这里。'
          : '管理员把您加入批次的参与名单后，批次会显示在这里。'
      }}
    </template>
    <el-table-column label="名称">
      <template #default="{ row }">
        <RouterLink v-if="isTeacher" :to="{ name: 'teacher-topics', params: { id: row.id } }">
          {{ row.name }}
        </RouterLink>
        <template v-else>{{ row.name }}</template>
      </template>
    </el-table-column>
    <el-table-column label="当前阶段" :formatter="(batch: Batch) => presentStage(batch)" />
    <el-table-column
      label="截止时间（北京时间）"
      :formatter="(batch: Batch) => (batch.stageEndAt ? formatTime(batch.stageEndAt) : '—')"
    />
  </el-table>
</template>
