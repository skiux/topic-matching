<script setup lang="ts">
/** The links between the pages of a batch */
defineProps<{ id: number; pages: { name: string; title: string }[] }>()
</script>

<template>
  <nav aria-label="批次的页面">
    <RouterLink v-for="{ name, title } in pages" :key="name" :to="{ name, params: { id } }">
      {{ title }}
    </RouterLink>
  </nav>
</template>

<style scoped>
nav {
  display: flex;
  gap: 24px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--el-border-color-light);
}

a {
  padding: 8px 0;
  font-size: 14px;
  color: var(--el-text-color-regular);
  text-decoration: none;
}

a[aria-current='page'] {
  color: var(--el-color-primary);
  border-bottom: 2px solid;
}
</style>
