<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const username = ref('')
const password = ref('')
const message = ref('')
const submitting = ref(false)

async function submit() {
  if (!username.value || !password.value) {
    message.value = '请输入用户名和密码'
    return
  }
  message.value = ''
  submitting.value = true
  try {
    await auth.login(username.value, password.value)
  } finally {
    submitting.value = false
  }

  if (auth.user) {
    // Any value is safe: the router never leaves this site, and its guard opens the user's home page
    // if the address is not a page of the user's role
    const { redirect } = route.query
    await router.replace(typeof redirect === 'string' ? redirect : '/')
  } else {
    message.value = '用户名或密码错误'
  }
}
</script>

<template>
  <main class="login">
    <h1>登录</h1>
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="用户名（学号或工号）">
        <el-input v-model="username" autocomplete="username" />
      </el-form-item>
      <el-form-item label="密码">
        <el-input
          v-model="password"
          type="password"
          show-password
          autocomplete="current-password"
        />
      </el-form-item>
      <el-alert v-if="message" class="message" :title="message" type="error" :closable="false" />
      <el-button class="submit" type="primary" native-type="submit" :loading="submitting">
        登录
      </el-button>
    </el-form>
    <p class="browsers">
      请使用桌面版 Chrome 或 Edge 的最近两个大版本，不保证能在手机浏览器中使用。
    </p>
  </main>
</template>

<style scoped>
.login {
  box-sizing: border-box;
  max-width: 400px;
  margin: 10vh auto 0;
  padding: 0 24px;
}

h1 {
  margin: 0 0 24px;
  font-size: 24px;
}

.message {
  margin-bottom: 18px;
}

.submit {
  width: 100%;
}

.browsers {
  margin-top: 24px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}
</style>
