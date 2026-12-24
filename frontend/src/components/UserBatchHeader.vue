<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { listBatches, type Batch } from '@/api/batches'
import BatchTitle from '@/components/BatchTitle.vue'
import PageNav from '@/components/PageNav.vue'
import { useAuthStore } from '@/stores/auth'
import { useRefresh } from '@/utils/refresh'

/** For teachers and students: the present stage of a batch and the links between its pages */
const { id, stage } = defineProps<{
  id: number
  /** The present one according to the page, which may load its data more often than the header */
  stage?: string
}>()

const TEACHER_PAGES = [
  { name: 'teacher-topics', title: '我的题目' },
  { name: 'teacher-applications', title: '处理申请' },
  { name: 'teacher-admissions', title: '录取结果' },
  { name: 'teacher-publications', title: '公示' },
]
const STUDENT_PAGES = [
  { name: 'student-topics', title: '可选题目' },
  { name: 'student-applications', title: '我的志愿' },
  { name: 'student-admissions', title: '录取结果' },
  { name: 'student-publications', title: '公示' },
]

const auth = useAuthStore()
const pages = computed(() => (auth.user?.role === 'TEACHER' ? TEACHER_PAGES : STUDENT_PAGES))
const batch = ref<Batch>()

async function load() {
  batch.value = (await listBatches()).find((other) => other.id === id)
}

useRefresh(load)
watch(
  () => stage,
  (_, before) => before && load(),
)
</script>

<template>
  <BatchTitle :batch="batch" :end-at="batch?.stageEndAt">
    <PageNav :id="id" :pages="pages" />
  </BatchTitle>
</template>
