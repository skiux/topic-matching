<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { fetchQuotaStatistics, type QuotaStatistics } from '@/api/quotas'
import BatchHeader from '@/components/BatchHeader.vue'
import SupplyTable from '@/components/SupplyTable.vue'
import TeacherQuotaTable from '@/components/TeacherQuotaTable.vue'

const { id } = defineProps<{ id: number }>()

const batch = ref<BatchDetails>()
const statistics = ref<QuotaStatistics>()

async function load() {
  ;[batch.value, statistics.value] = await Promise.all([fetchBatch(id), fetchQuotaStatistics(id)])
}

onMounted(load)
</script>

<template>
  <template v-if="batch && statistics">
    <BatchHeader :batch="batch" />
    <h2>供需</h2>
    <SupplyTable :statistics="statistics" />
    <h2>教师名额</h2>
    <TeacherQuotaTable :batch="batch" @change="load" />
  </template>
</template>
