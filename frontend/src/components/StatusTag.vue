<script setup lang="ts">
import type { Status } from '@/utils/status'

/** A status in its colour. Administrators see the code as well when they point at it (SRS 6.1) */
defineProps<{ status: Status; code?: string }>()
</script>

<template>
  <el-tag :type="status.tone" :title="code" disable-transitions>{{ status.text }}</el-tag>
</template>
