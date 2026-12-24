<script setup lang="ts">
import { computed, ref } from 'vue'
import { listBatches, type Batch } from '@/api/batches'
import PageSection from '@/components/PageSection.vue'
import StatusTag from '@/components/StatusTag.vue'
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
const waiting = computed(() =>
  (batches.value ?? []).flatMap((batch) =>
    (toDos.value[batch.id] ?? []).map((toDo) => ({ ...toDo, batch })),
  ),
)

useRefresh(async () => {
  const loaded = await listBatches()
  const load = isTeacher.value ? teacherToDos : studentToDos
  const present = loaded.filter(({ status }) => status === 'IN_PROGRESS')
  try {
    const found = await Promise.all(present.map(async ({ id }) => [id, await load(id)] as const))
    toDos.value = Object.fromEntries(found)
  } finally {
    // Not earlier, because the to-dos stand above the batches and would push them away from the pointer
    batches.value = loaded
  }
})
</script>

<template>
  <h1>批次</h1>
  <template v-if="batches">
    <PageSection v-if="waiting.length" title="待办">
      <ul>
        <li v-for="{ batch, text, page, open } in waiting" :key="batch.id + text">
          <RouterLink :to="{ name: page, params: { id: batch.id } }" :class="{ open }">
            <span class="hint">{{ batch.name }}</span>
            {{ text }}
          </RouterLink>
        </li>
      </ul>
    </PageSection>
    <PageSection title="我的批次">
      <el-table :data="batches">
        <template #empty>
          暂无批次。{{
            isTeacher
              ? '管理员在批次中为您分配名额后，批次会显示在这里。'
              : '管理员把您加入批次的参与名单后，批次会显示在这里。'
          }}
        </template>
        <el-table-column label="名称" min-width="180">
          <template #default="{ row }">
            <RouterLink
              :to="{
                name: isTeacher ? 'teacher-topics' : 'student-topics',
                params: { id: row.id },
              }"
            >
              {{ row.name }}
            </RouterLink>
          </template>
        </el-table-column>
        <el-table-column label="当前阶段" width="200">
          <template #default="{ row }">
            <StatusTag
              :status="{
                text: presentStage(row as Batch),
                tone: row.currentStage ? 'primary' : 'info',
              }"
            />
          </template>
        </el-table-column>
        <el-table-column label="截止时间" min-width="260">
          <template #default="{ row }">{{
            row.stageEndAt ? deadline(row.stageEndAt) : '—'
          }}</template>
        </el-table-column>
      </el-table>
    </PageSection>
  </template>
</template>

<style scoped>
ul {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 0;
  list-style: none;
}

li a {
  display: block;
  padding: 12px 16px;
  color: var(--el-text-color-primary);
  background: var(--el-bg-color-page);
  border-left: 3px solid var(--el-border-color);
  border-radius: 6px;
}

li .open {
  background: var(--el-color-warning-light-9);
  border-color: var(--el-color-warning);
}

li .hint {
  display: block;
}
</style>
