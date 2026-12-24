<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import BatchHeader from '@/components/BatchHeader.vue'

/** The history of the batch or of one student or topic in it (BR-14); the conditions are in the address */
const { id } = defineProps<{ id: number; studentNo: string; topicId?: number; page: number }>()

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
