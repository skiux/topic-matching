<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchBatch, type BatchDetails } from '@/api/batches'
import { fetchQuotaStatistics, type QuotaStatistics } from '@/api/quotas'
import BatchHeader from '@/components/BatchHeader.vue'
import PageSection from '@/components/PageSection.vue'
import StatList from '@/components/StatList.vue'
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
    <PageSection
      title="供需"
      hint="只计已通过的题目。配额是上限，各专业配额之和可以大于题目容量；专业的可录余量按每题的题目余量和该专业配额余量中较小的一个合计。"
    >
      <SupplyTable :statistics="statistics" />
    </PageSection>
    <PageSection
      title="教师名额"
      hint="未设置名额的教师不参加本批次。名额不能低于已占用的数量和有效题目（待审核、已通过）的容量之和；轮次进行中只能调增。"
    >
      <StatList
        :items="[
          { label: '名额合计', value: statistics.teacherCapacity },
          { label: '已占用', value: statistics.teacherOccupied },
        ]"
      />
      <TeacherQuotaTable :batch="batch" @change="load" />
    </PageSection>
  </template>
</template>
