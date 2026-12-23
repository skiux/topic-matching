<script setup lang="ts">
import { enough, type Supply } from '@/utils/supply'

/** The numbers that count when a round begins or is frozen (BR-08) */
defineProps<{ supply: Supply }>()
</script>

<template>
  <p>
    可录名额 {{ supply.freePlaces }} / 未匹配人数 {{ supply.unmatched }}
    <span v-if="!enough(supply)" class="error">不足</span>
  </p>
  <table>
    <thead>
      <tr>
        <th>专业</th>
        <th>可录名额</th>
        <th>未匹配人数</th>
        <th></th>
      </tr>
    </thead>
    <tbody>
      <tr v-for="major in supply.majors" :key="major.majorId">
        <td>{{ major.majorName }}</td>
        <td>{{ major.freePlaces }}</td>
        <td>{{ major.unmatched }}</td>
        <td class="error">{{ enough(major) ? '' : '不足' }}</td>
      </tr>
    </tbody>
  </table>
</template>

<style scoped>
table {
  margin-bottom: 16px;
}

th,
td {
  padding: 4px 24px 4px 0;
  text-align: left;
}

.error {
  color: var(--el-color-danger);
}
</style>
