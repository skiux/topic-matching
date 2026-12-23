<script setup lang="ts">
import { computed, ref } from 'vue'
import { listBatches, type Batch } from '@/api/batches'
import { useAuthStore } from '@/stores/auth'
import { deadline, presentStage } from '@/utils/batch'
import { useRefresh } from '@/utils/refresh'
import { studentToDos, teacherToDos, type ToDo } from '@/utils/toDos'

/** The home page of teachers and students: their batches and what waits for them there */
const auth = useAuthStore()
const isTeacher = computed(() => auth.user?.role === 'TEACHER')
const batches = ref<Batch[]>()
/** By the id of the batch */
const toDos = ref<Record<number, ToDo[]>>({})

useRefresh(async () => {
  const loaded = await listBatches()
  batches.value = loaded
  const load = isTeacher.value ? teacherToDos : studentToDos
  const present = loaded.filter(({ status }) => status === 'IN_PROGRESS')
  const found = await Promise.all(present.map(async ({ id }) => [id, await load(id)] as const))
  toDos.value = Object.fromEntries(found)
})
</script>

<template>
  <h1>批次</h1>
  <p>
    <RouterLink :to="{ name: isTeacher ? 'teacher-profile' : 'student-profile' }">
      个人资料
    </RouterLink>
  </p>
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
        <RouterLink
          :to="{ name: isTeacher ? 'teacher-topics' : 'student-topics', params: { id: row.id } }"
        >
          {{ row.name }}
        </RouterLink>
      </template>
    </el-table-column>
    <el-table-column label="当前阶段">
      <template #default="{ row }">
        {{ presentStage(row as Batch) }}
        <div v-if="row.stageEndAt" class="hint">{{ deadline(row.stageEndAt) }}</div>
      </template>
    </el-table-column>
    <el-table-column label="待办" min-width="200">
      <template #default="{ row }">
        <div v-for="{ text, page } in toDos[row.id]" :key="text">
          <RouterLink :to="{ name: page, params: { id: row.id } }">{{ text }}</RouterLink>
        </div>
      </template>
    </el-table-column>
  </el-table>
</template>

<style scoped>
.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
