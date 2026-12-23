<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()

/** The pages in router/index.ts that have a title for the menu */
const items = computed(() => route.matched[0]!.children.filter(({ meta }) => meta?.menu))
const active = computed(() => {
  const present = route.meta.menuPath ?? route.path
  return items.value.find(({ path }) => present.startsWith(path))?.path
})
</script>

<template>
  <div class="admin">
    <el-menu class="menu" router :default-active="active">
      <el-menu-item v-for="{ path, meta } in items" :key="path" :index="path">
        {{ meta?.menu }}
      </el-menu-item>
    </el-menu>
    <main>
      <RouterView />
    </main>
  </div>
</template>

<style scoped>
.admin {
  display: flex;
  min-height: calc(100vh - 57px);
}

.menu {
  flex: 0 0 180px;
}

main {
  flex: 1;
  min-width: 0;
  padding: 24px;
}

main :deep(h1) {
  margin: 0 0 16px;
  font-size: 20px;
}

main :deep(h2) {
  margin: 32px 0 16px;
  font-size: 16px;
}
</style>
