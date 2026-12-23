<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import BatchHeader from '@/components/BatchHeader.vue'

/** Topics are assigned by hand, admissions are revoked (FR-14) */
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
