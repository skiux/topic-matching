<script setup lang="ts">
import { enough, type Supply } from '@/utils/supply'
import StatList from './StatList.vue'

/** The numbers that count when a round begins or is frozen (BR-08) */
defineProps<{ supply: Supply }>()

const missing = (places: { freePlaces: number; unmatched: number }) =>
  places.unmatched - places.freePlaces
</script>

<template>
  <StatList
    :items="[
      { label: '可录名额', value: supply.freePlaces },
      { label: '未匹配人数', value: supply.unmatched },
      ...(enough(supply) ? [] : [{ label: '不足', value: missing(supply), danger: true }]),
    ]"
  />
  <el-table v-if="supply.majors.length" :data="supply.majors">
    <el-table-column prop="majorName" label="专业" min-width="160" />
    <el-table-column prop="freePlaces" label="可录名额" width="110" />
    <el-table-column prop="unmatched" label="未匹配人数" width="110" />
    <el-table-column label="是否足够" width="130">
      <template #default="{ row }">
        <span v-if="enough(row as Supply)">足够</span>
        <el-tag v-else type="danger" disable-transitions>
          不足 {{ missing(row as Supply) }}
        </el-tag>
      </template>
    </el-table-column>
  </el-table>
</template>
