<script setup lang="ts">
import UserBatchHeader from '@/components/UserBatchHeader.vue'

const { id } = defineProps<{ id: number }>()
</script>

<template>
  <UserBatchHeader :id="id" />
  <h1>录取结果</h1>
</template>
