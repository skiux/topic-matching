<script setup lang="ts">
import type { BatchDetails } from '@/api/batches'

/** The name of a batch and the links between its pages */
defineProps<{ batch: BatchDetails }>()

const PAGES = [
  { name: 'batch', title: '批次设置' },
  { name: 'batch-participants', title: '参与名单' },
  { name: 'batch-quotas', title: '名额与供需' },
  { name: 'batch-topics', title: '题目' },
]
</script>

<template>
  <h1>{{ batch.name }}</h1>
  <nav aria-label="批次的页面">
    <RouterLink
      v-for="{ name, title } in PAGES"
      :key="name"
      :to="{ name, params: { id: batch.id } }"
    >
      {{ title }}
    </RouterLink>
  </nav>
</template>

<style scoped>
nav {
  display: flex;
  gap: 24px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--el-border-color-light);
}

a {
  padding: 8px 0;
  font-size: 14px;
  color: var(--el-text-color-regular);
  text-decoration: none;
}

a[aria-current='page'] {
  color: var(--el-color-primary);
  border-bottom: 2px solid;
}
</style>
