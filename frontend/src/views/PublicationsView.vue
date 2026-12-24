<script setup lang="ts">
import PageSection from '@/components/PageSection.vue'
import PublicationReader from '@/components/PublicationReader.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'

const { id } = defineProps<{ id: number }>()
</script>

<template>
  <UserBatchHeader :id="id" />
  <PageSection title="已发布的公示">
    <PublicationReader :batch-id="id" />
  </PageSection>
</template>
