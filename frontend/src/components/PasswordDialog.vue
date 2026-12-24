<script setup lang="ts">
import { ElMessage } from 'element-plus'
import type { NewPassword } from '@/api/users'

/** Shows a new password once; closing the dialog drops it */
const created = defineModel<NewPassword>()
defineEmits<{ closed: [] }>()

async function copy(password: string) {
  try {
    await navigator.clipboard.writeText(password)
    ElMessage.success('已复制')
  } catch {
    ElMessage.error('无法复制，请手动选择密码')
  }
}
</script>

<template>
  <el-dialog
    :model-value="!!created"
    title="新密码"
    width="520px"
    :close-on-click-modal="false"
    :close-on-press-escape="false"
    @update:model-value="created = undefined"
    @closed="$emit('closed')"
  >
    <div v-if="created" class="content">
      <p>账号：{{ created.user.username }}</p>
      <p>
        密码：<code>{{ created.password }}</code>
        <el-button class="copy" size="small" @click="copy(created.password)">复制密码</el-button>
      </p>
      <el-alert
        type="warning"
        show-icon
        :closable="false"
        title="密码只显示这一次，关闭后不能再查看。请先保存并转交给使用者。"
      />
    </div>
    <template #footer>
      <el-button type="primary" @click="created = undefined">已保存，关闭</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

code {
  font-size: 18px;
}

.copy {
  margin-left: 12px;
}
</style>
