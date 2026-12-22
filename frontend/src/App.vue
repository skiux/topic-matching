<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const ROLE_NAMES = { ADMIN: '管理员', TEACHER: '教师', STUDENT: '学生' }

const auth = useAuthStore()
const router = useRouter()
const loggingOut = ref(false)

async function logout() {
  loggingOut.value = true
  try {
    await auth.logout()
    await router.push({ name: 'login' })
  } finally {
    loggingOut.value = false
  }
}
</script>

<template>
  <header class="app-header">
    <span class="app-title">选题双选与调剂系统</span>
    <template v-if="auth.user">
      <span>{{ auth.user.username }}（{{ ROLE_NAMES[auth.user.role] }}）</span>
      <el-button :loading="loggingOut" @click="logout">退出</el-button>
    </template>
  </header>
  <RouterView />
</template>

<style>
body {
  margin: 0;
  font-family: var(--el-font-family);
  color: var(--el-text-color-primary);
}
</style>

<style scoped>
.app-header {
  display: flex;
  align-items: center;
  gap: 16px;
  height: 56px;
  padding: 0 24px;
  border-bottom: 1px solid var(--el-border-color-light);
}

.app-title {
  margin-right: auto;
  font-size: 18px;
  font-weight: 600;
}
</style>
