<script setup lang="ts">
import { ref, useTemplateRef } from 'vue'
import { importErrors, type ErrorItem } from '@/api/errors'
import { downloadCsv } from '@/utils/csv'
import { useSubmit } from '@/utils/submit'
import ImportErrors from './ImportErrors.vue'

/** Imports a file (api.md, section 2.8), which the server accepts or rejects as a whole */
const { name, columns, upload } = defineProps<{
  /** Of the template, without its extension */
  name: string
  columns: string[]
  upload: (file: File) => Promise<void>
}>()

const { submitting, submit } = useSubmit()
const input = useTemplateRef('input')
const chosen = ref<string>()
const rejected = ref<{ name: string; errors: ErrorItem[] }>()

function showChosen() {
  chosen.value = input.value?.files?.[0]?.name
}

function send() {
  const { value: element } = input
  const file = element?.files?.[0]
  if (!file) return
  rejected.value = undefined
  return submit(async () => {
    try {
      await upload(file)
    } catch (error) {
      const errors = importErrors(error)
      if (!errors) throw error
      rejected.value = { name: file.name, errors }
    } finally {
      // Browsers do not send a chosen file that has been changed since, so it has to be chosen again
      element.value = ''
      chosen.value = undefined
    }
  })
}
</script>

<template>
  <form @submit.prevent="send">
    <el-button @click="downloadCsv(`${name}.csv`, [columns])">下载模板</el-button>
    <el-button tag="label" class="choose" :disabled="submitting">
      选择文件
      <input
        ref="input"
        type="file"
        accept=".xlsx,.csv"
        aria-label="选择文件"
        required
        :disabled="submitting"
        @change="showChosen"
      />
    </el-button>
    <span :class="{ hint: !chosen }">{{ chosen ?? '未选择文件' }}</span>
    <el-button type="primary" native-type="submit" :loading="submitting">导入</el-button>
  </form>
  <p class="hint">接受 .xlsx 和 UTF-8 编码的 .csv，最多 5000 行、2 MB</p>
  <template v-if="rejected">
    <el-alert
      type="error"
      show-icon
      :closable="false"
      :title="`${rejected.name} 有 ${rejected.errors.length} 处错误，没有导入任何内容。请改正后重新选择文件。`"
    />
    <ImportErrors :errors="rejected.errors" />
  </template>
</template>

<style scoped>
form {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

form .el-button {
  margin: 0;
}

.choose {
  position: relative;
}

.choose:focus-within {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 1px;
}

/* Covers the button, so that the browser shows its messages there and a file can be dropped on it */
input {
  position: absolute;
  inset: 0;
  width: 100%;
  font-size: 0;
  cursor: pointer;
  opacity: 0;
}
</style>
