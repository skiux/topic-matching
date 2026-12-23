<script setup lang="ts">
import { onMounted, ref } from 'vue'
import type { Role } from '@/api/auth'
import {
  createAdmin,
  disableUser,
  listUsers,
  resetPassword,
  type NewPassword,
  type User,
  type UserFilter,
  type UserPage,
} from '@/api/users'
import PasswordDialog from '@/components/PasswordDialog.vue'
import { useAuthStore } from '@/stores/auth'
import { ROLE_NAMES } from '@/utils/role'
import { confirm, useSubmit } from '@/utils/submit'
import { formatTime } from '@/utils/time'

const PAGE_SIZE = 20

const auth = useAuthStore()
const { submitting, errors, submit } = useSubmit()

const username = ref('')
const role = ref<Role | ''>('')
/** The conditions of the list shown, which stay the same while others are entered */
let filter: UserFilter = {}
const page = ref(1)
const users = ref<UserPage>()
const loading = ref(false)

const newUsername = ref('')
const created = ref<NewPassword>()

async function load() {
  loading.value = true
  try {
    users.value = await listUsers(filter, page.value, PAGE_SIZE)
  } finally {
    loading.value = false
  }
}

onMounted(load)

function search() {
  filter = { username: username.value.trim() || undefined, role: role.value || undefined }
  page.value = 1
  return load()
}

const isSelf = (name: string) => name === auth.user?.username

async function create() {
  if (!(await confirm(`确定新建管理员账号 ${newUsername.value} 吗？它拥有全部管理权限。`))) return
  await submit(async () => {
    created.value = await createAdmin(newUsername.value)
    newUsername.value = ''
    await load()
  })
}

async function reset(id: number, name: string) {
  const consequence = isSelf(name)
    ? '这是您当前登录的账号，重置后须用新密码重新登录。'
    : '原密码立即失效，已登录的会话会被退出。'
  if (!(await confirm(`确定重置账号 ${name} 的密码吗？${consequence}`))) return
  // Without loading the list again: after a reset of the own password that would lead to the login
  // page before the new password has been read
  await submit(async () => {
    created.value = await resetPassword(id)
  })
}

async function disable(id: number, name: string) {
  const text = `确定停用账号 ${name} 吗？它将不能再登录，并且不能在页面上重新启用。`
  if (!(await confirm(text))) return
  await submit(async () => {
    await disableUser(id, load)
    await load()
  })
}
</script>

<template>
  <h1>账号</h1>

  <el-form inline @submit.prevent="create">
    <el-form-item label="新管理员的用户名" :error="errors.username">
      <el-input v-model="newUsername" maxlength="50" required autocomplete="off" />
    </el-form-item>
    <el-form-item>
      <el-button native-type="submit" :loading="submitting">新建管理员</el-button>
    </el-form-item>
  </el-form>

  <el-form inline @submit.prevent="search">
    <el-form-item label="用户名包含">
      <el-input v-model="username" autocomplete="off" />
    </el-form-item>
    <el-form-item label="角色">
      <el-radio-group v-model="role">
        <el-radio value="">全部</el-radio>
        <el-radio v-for="(name, value) in ROLE_NAMES" :key="value" :value="value">
          {{ name }}
        </el-radio>
      </el-radio-group>
    </el-form-item>
    <el-form-item>
      <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
    </el-form-item>
  </el-form>

  <template v-if="users">
    <el-table :data="users.items" empty-text="没有符合条件的账号">
      <el-table-column prop="username" label="用户名" />
      <el-table-column label="角色" :formatter="(user: User) => ROLE_NAMES[user.role]" />
      <el-table-column
        label="状态"
        :formatter="(user: User) => (user.enabled ? '正常' : '已停用')"
      />
      <el-table-column label="创建时间" :formatter="(user: User) => formatTime(user.createdAt)" />
      <el-table-column label="操作" width="320">
        <template #default="{ row }">
          <el-button size="small" :disabled="submitting" @click="reset(row.id, row.username)"
            >重置密码</el-button
          >
          <el-button
            v-if="row.enabled"
            size="small"
            type="danger"
            :disabled="submitting || isSelf(row.username)"
            @click="disable(row.id, row.username)"
          >
            停用
          </el-button>
          <span v-if="isSelf(row.username)" class="reason">不能停用自己的账号</span>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      v-model:current-page="page"
      class="pages"
      layout="total, prev, pager, next"
      :page-size="PAGE_SIZE"
      :total="users.total"
      :disabled="loading"
      @current-change="load"
    />
  </template>

  <PasswordDialog v-model="created" />
</template>

<style scoped>
.pages {
  margin-top: 16px;
}

.reason {
  margin-left: 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
