<script setup lang="ts">
import PublicationReader from '@/components/PublicationReader.vue'
import UserBatchHeader from '@/components/UserBatchHeader.vue'

const { id } = defineProps<{ id: number }>()
</script>

<template>
  <UserBatchHeader :id="id" />
  <h1>公示</h1>
  <PublicationReader :batch-id="id" />
</template>
