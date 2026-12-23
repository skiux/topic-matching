<script setup lang="ts">
import type { BatchDetails } from '@/api/batches'
import PageNav from '@/components/PageNav.vue'

/** For administrators: the name of a batch and the links between its pages */
defineProps<{ batch: BatchDetails }>()

const PAGES = [
  { name: 'batch', title: '批次设置' },
  { name: 'batch-participants', title: '参与名单' },
  { name: 'batch-quotas', title: '名额与供需' },
  { name: 'batch-topics', title: '题目' },
  { name: 'batch-statistics', title: '统计' },
  { name: 'batch-publications', title: '公示' },
]
</script>

<template>
  <h1>{{ batch.name }}</h1>
  <PageNav :id="batch.id" :pages="PAGES" />
</template>
