<script setup lang="ts">
import type { BatchDetails } from '@/api/batches'
import BatchTitle from '@/components/BatchTitle.vue'
import PageNav from '@/components/PageNav.vue'
import { presentWindow } from '@/utils/batch'

/** For administrators: a batch, its present stage and the links between its pages */
defineProps<{ batch: BatchDetails }>()

const PAGES = [
  { name: 'batch', title: '批次设置' },
  { name: 'batch-participants', title: '参与名单' },
  { name: 'batch-quotas', title: '名额与供需' },
  { name: 'batch-topics', title: '题目' },
  { name: 'batch-statistics', title: '统计' },
  { name: 'batch-allocation', title: '调剂' },
  { name: 'batch-fallback', title: '人工兜底' },
  { name: 'batch-publications', title: '公示与结束' },
  { name: 'batch-logs', title: '流水' },
]
</script>

<template>
  <BatchTitle :batch="batch" :code="batch.status" :end-at="presentWindow(batch)?.endAt">
    <PageNav :id="batch.id" :pages="PAGES" />
  </BatchTitle>
</template>
