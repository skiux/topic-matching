<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import BatchHeader from '@/components/BatchHeader.vue'

/** Freezes the allocation round, shows the plan and commits it or gives it up (FR-05) */
const { id } = defineProps<{ id: number }>()

const batch = ref<BatchDetails>()

async function load() {
  batch.value = await fetchBatch(id)
}

onMounted(load)
</script>

<template>
  <template v-if="batch">
    <BatchHeader :batch="batch" />
  </template>
</template>
