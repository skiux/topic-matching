<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import BatchHeader from '@/components/BatchHeader.vue'

const { id } = defineProps<{ id: number }>()

const batch = ref<BatchDetails>()

onMounted(async () => {
  batch.value = await fetchBatch(id)
})
</script>

<template>
  <BatchHeader v-if="batch" :batch="batch" />
</template>
