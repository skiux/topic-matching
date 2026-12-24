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
    <el-menu class="menu" router :default-active="active">
      <el-menu-item v-for="{ path, meta } in items" :key="path" :index="path" :title="meta?.menu">
        <el-icon aria-hidden="true"><component :is="ICONS[path]" /></el-icon>
        <span>{{ meta?.menu }}</span>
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
  box-sizing: border-box;
  flex: 0 0 188px;
  padding: 12px 8px;
}

.menu .el-menu-item {
  height: 40px;
  margin-bottom: 4px;
  border-radius: 6px;
}

.menu .is-active {
  font-weight: 600;
  background: var(--el-color-primary-light-9);
}

/* Only the icons, for narrow windows */
@media (width < 1000px) {
  .menu {
    --el-menu-base-level-padding: 0px;

    flex-basis: 64px;
  }

  .menu .el-menu-item {
    justify-content: center;
  }

  .menu .el-icon {
    margin: 0;
  }

  .menu span {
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
