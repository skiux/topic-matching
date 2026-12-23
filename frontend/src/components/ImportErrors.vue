<script setup lang="ts">
import { computed, ref } from 'vue'
import type { ErrorItem } from '@/api/errors'

const { errors } = defineProps<{ errors: ErrorItem[] }>()

/** A file can have thousands of errors, too many to show at once */
const PAGE_SIZE = 100
const page = ref(1)

const shown = computed(() => {
  const ofFile = errors.filter(({ row }) => !row)
  const sorted = [...ofFile, ...errors.filter(({ row }) => row)]
  return sorted.slice((page.value - 1) * PAGE_SIZE, page.value * PAGE_SIZE)
})
</script>

<template>
  <el-table :data="shown" size="small">
    <el-table-column
      label="行号"
      width="100"
      :formatter="(e: ErrorItem) => `${e.row ?? '整个文件'}`"
    />
    <el-table-column label="列" width="140" :formatter="(e: ErrorItem) => e.field ?? '—'" />
    <el-table-column label="原因" prop="reason" />
  </el-table>
  <el-pagination
    v-model:current-page="page"
    layout="total, prev, pager, next"
    :page-size="PAGE_SIZE"
    :total="errors.length"
    hide-on-single-page
  />
</template>
