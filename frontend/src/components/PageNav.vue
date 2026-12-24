<script setup lang="ts">
/**
 * The links between the pages of a batch. A page below one of them names it in its route (meta.tab) and keeps
 * the conditions of that page in its own address, for the way back.
 */
defineProps<{ id: number; pages: { name: string; title: string }[] }>()
</script>

<template>
  <nav aria-label="批次的页面">
    <RouterLink
      v-for="{ name, title } in pages"
      :key="name"
      :to="{ name, params: { id }, query: name === $route.meta.tab ? $route.query : undefined }"
      v-bind="name === $route.meta.tab ? { 'aria-current': 'true' } : {}"
    >
      {{ title }}
    </RouterLink>
  </nav>
</template>

<style scoped>
nav {
  display: flex;
  flex-wrap: wrap;
  gap: 0 20px;
  margin-top: 8px;
}

a {
  padding: 10px 0;
  color: var(--el-text-color-regular);
  text-decoration: none;
  border-bottom: 2px solid transparent;
}

a:hover {
  color: var(--el-color-primary);
}

a[aria-current] {
  font-weight: 600;
  color: var(--el-color-primary);
  border-color: currentcolor;
}
</style>
