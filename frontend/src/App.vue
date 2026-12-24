<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { mayLeave } from '@/utils/leave'
import { ROLE_NAMES } from '@/utils/role'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

/** For teachers and students; administrators have a menu at the side */
const profile = computed(() => {
  if (auth.user?.role === 'TEACHER') return 'teacher-profile'
  return auth.user?.role === 'STUDENT' ? 'student-profile' : undefined
})

async function logout() {
  if (!(await mayLeave())) return
  auth.loggingOut = true
  try {
    await auth.logout()
    await router.push({ name: 'login' })
  } finally {
    auth.loggingOut = false
  }
}
</script>

<template>
  <header class="app-header">
    <RouterLink class="brand" to="/"> 选题双选与调剂系统 </RouterLink>
    <nav v-if="profile" aria-label="主导航">
      <RouterLink to="/" :aria-current="route.name !== profile || undefined">批次</RouterLink>
      <RouterLink :to="{ name: profile }">个人资料</RouterLink>
    </nav>
    <div v-if="auth.user" class="user">
      <span>{{ auth.user.name ?? auth.user.username }}（{{ ROLE_NAMES[auth.user.role] }}）</span>
      <el-button :loading="auth.loggingOut" @click="logout">退出</el-button>
    </div>
  </header>
  <RouterView />
</template>

<style scoped>
.app-header {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  gap: 32px;
  height: 56px;
  padding: 0 24px;
  background: var(--el-bg-color);
  border-bottom: 1px solid var(--el-border-color-light);
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 16px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  text-decoration: none;
  white-space: nowrap;
}

/* Stands for a logo */
.brand::before {
  width: 28px;
  font-size: 15px;
  line-height: 28px;
  color: white;
  text-align: center;
  content: '选' / '';
  background: var(--el-color-primary);
  border-radius: 7px;
}

nav {
  display: flex;
  gap: 24px;
  white-space: nowrap;
}

nav a {
  color: var(--el-text-color-regular);
  text-decoration: none;
}

nav a:hover,
nav a[aria-current] {
  color: var(--el-color-primary);
}

.user {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-left: auto;
  white-space: nowrap;
}
</style>
