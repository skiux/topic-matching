<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Calendar, Upload, User } from '@element-plus/icons-vue'

const route = useRoute()
const ICONS: Record<string, typeof User> = {
  '/admin/batches': Calendar,
  '/admin/imports': Upload,
  '/admin/users': User,
}

/** The pages in router/index.ts that have a title for the menu */
const items = computed(() => route.matched[0]!.children.filter(({ meta }) => meta?.menu))
const active = computed(() => {
  const present = route.meta.menuPath ?? route.path
  return items.value.find(({ path }) => present.startsWith(path))?.path
})
</script>

<template>
  <div class="admin">
    <nav aria-label="主导航">
      <RouterLink
        v-for="{ path, meta } in items"
        :key="path"
        :to="path"
        :title="meta?.menu"
        :aria-current="path === active || undefined"
      >
        <el-icon :size="18" aria-hidden="true"><component :is="ICONS[path]" /></el-icon>
        <span>{{ meta?.menu }}</span>
      </RouterLink>
    </nav>
    <main>
      <!-- Another batch or topic is another page, also after a leap in the history of the browser -->
      <RouterView :key="route.path" />
    </main>
  </div>
</template>

<style scoped>
.admin {
  display: flex;
  min-height: calc(100vh - 57px);
}

/* Stays below the head of the page, which is 57 px high */
nav {
  position: sticky;
  top: 57px;
  box-sizing: border-box;
  display: flex;
  flex: 0 0 188px;
  flex-direction: column;
  gap: 4px;
  height: calc(100vh - 57px);
  padding: 12px 8px;
  background: var(--el-bg-color);
  border-right: 1px solid var(--el-border-color-light);
}

nav a {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 0 20px;
  color: var(--el-text-color-primary);
  text-decoration: none;
  border-radius: 6px;
}

nav a:hover {
  background: var(--el-bg-color-page);
}

nav a[aria-current] {
  font-weight: 600;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

/* Only the icons, for narrow windows */
@media (width < 1000px) {
  nav {
    flex-basis: 64px;
  }

  nav a {
    justify-content: center;
    padding: 0;
  }

  nav span {
    display: none;
  }
}

main {
  box-sizing: border-box;
  flex: 1;
  min-width: 0;
  max-width: 1400px;
  padding: 20px 24px 40px;
}
</style>
