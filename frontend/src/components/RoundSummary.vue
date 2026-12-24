<script setup lang="ts">
import type { CurrentRound } from '@/api/studentTopics'
import PageSection from '@/components/PageSection.vue'
import StatList from '@/components/StatList.vue'
import { roundFigures, roundReason } from '@/utils/studentTopic'

/** For students: the present round, their applications in it and why they cannot apply; the slot explains the rules */
defineProps<{ round: CurrentRound }>()
</script>

<template>
  <PageSection title="填报情况">
    <StatList :items="roundFigures(round)" />
    <el-alert
      v-if="round.unavailableReason"
      type="info"
      show-icon
      :closable="false"
      :title="roundReason(round)"
    />
    <slot />
  </PageSection>
</template>
