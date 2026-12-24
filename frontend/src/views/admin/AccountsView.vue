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
} from '@/api/users'
import PageSection from '@/components/PageSection.vue'
import PasswordDialog from '@/components/PasswordDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useAuthStore } from '@/stores/auth'
import { useRisk } from '@/utils/leave'
import { PAGE_SIZE, usePages } from '@/utils/pages'
import { ROLE_NAMES } from '@/utils/role'
import { confirm, useSubmit } from '@/utils/submit'
import { formatTime } from '@/utils/time'

const auth = useAuthStore()
const { submitting, errors, submit } = useSubmit()

const username = ref('')
const role = ref<Role | ''>('')
const {
  page,
  list: users,
  loading,
  load,
  search,
} = usePages(listUsers, () => ({
  username: username.value.trim() || undefined,
  role: role.value || undefined,
}))

const newUsername = ref('')
const created = ref<NewPassword>()
useRisk(() => created.value && '新密码只显示这一次，离开后不能再查看。')

onMounted(load)

const isSelf = (name: string) => name === auth.user?.username

/** Has the focus again when the new password has been read */
let opener: Element | null = null

async function create() {
  opener = document.activeElement
  if (!(await confirm(`确定新建管理员账号 ${newUsername.value} 吗？它拥有全部管理权限。`))) return
  await submit(async () => {
    created.value = await createAdmin(newUsername.value)
    newUsername.value = ''
    await load()
  })
}

async function reset(id: number, name: string) {
  opener = document.activeElement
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
  if (!(await confirm(text, true))) return
  await submit(async () => {
    await disableUser(id, load)
    await load()
  })
}
</script>

<template>
  <h1>账号</h1>

  <PageSection title="新建管理员">
    <el-form inline @submit.prevent="create">
      <el-form-item label="新管理员的用户名" :error="errors.username">
        <el-input v-model="newUsername" maxlength="50" required autocomplete="off" />
      </el-form-item>
      <el-form-item>
        <el-button native-type="submit" :loading="submitting">新建管理员</el-button>
      </el-form-item>
    </el-form>
  </PageSection>

  <PageSection title="账号列表">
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
      <el-table :data="users.items" row-key="id" empty-text="没有符合条件的账号">
        <el-table-column prop="username" label="用户名" min-width="120" />
        <el-table-column
          label="角色"
          width="84"
          :formatter="(user: User) => ROLE_NAMES[user.role]"
        />
        <el-table-column label="状态" width="92">
          <template #default="{ row }">
            <StatusTag
              :status="
                row.enabled ? { text: '正常', tone: 'success' } : { text: '已停用', tone: 'info' }
              "
            />
          </template>
        </el-table-column>
        <el-table-column
          label="创建时间"
          width="150"
          :formatter="(user: User) => formatTime(user.createdAt)"
        />
        <el-table-column label="操作" width="165" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              :disabled="submitting"
              @click="reset(row.id, row.username)"
            >
              重置密码
            </el-button>
            <el-button
              v-if="row.enabled"
              link
              type="danger"
              size="small"
              :disabled="submitting || isSelf(row.username)"
              @click="disable(row.id, row.username)"
            >
              停用
            </el-button>
            <div v-if="isSelf(row.username)" class="hint">不能停用自己的账号</div>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="page"
        layout="total, prev, pager, next"
        :page-size="PAGE_SIZE"
        :total="users.total"
        :disabled="loading"
        @current-change="load"
      />
    </template>
  </PageSection>

  <PasswordDialog v-model="created" @closed="(opener as HTMLElement | null)?.focus()" />
</template>
