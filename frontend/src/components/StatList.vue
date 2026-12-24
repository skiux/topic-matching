<script setup lang="ts">
/** Figures side by side, each below its name */
defineProps<{
  items: {
    label: string
    value: string | number
    /** Of a status, for administrators, see StatusTag */
    code?: string
    /** A shortage */
    danger?: boolean
  }[]
}>()
</script>

<template>
  <dl>
    <div v-for="{ label, value, code, danger } in items" :key="label" :title="code">
      <dt>{{ label }}</dt>
      <dd :class="{ danger }">{{ value }}</dd>
    </div>
  </dl>
</template>

<style scoped>
dl {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

div {
  box-sizing: border-box;
  flex: 1;
  min-width: 110px;
  max-width: 240px;
  padding: 12px 16px;
  background: var(--el-bg-color-page);
  border-radius: 8px;
}

dt {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

dd {
  font-size: 22px;
  font-weight: 600;
  line-height: 1.4;
  font-variant-numeric: tabular-nums;
}

.danger {
  color: var(--el-color-danger);
}
</style>
