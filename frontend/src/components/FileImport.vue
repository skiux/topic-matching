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
  /** Why nothing can be imported at present */
  disabled?: string
}>()

const { submitting, submit } = useSubmit()
const input = useTemplateRef('input')
const rejected = ref<{ name: string; errors: ErrorItem[] }>()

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
    }
  })
}
</script>

<template>
  <form @submit.prevent="send">
    <el-button @click="downloadCsv(`${name}.csv`, [columns])">下载模板</el-button>
    <input
      ref="input"
      type="file"
      accept=".xlsx,.csv"
      aria-label="选择文件"
      required
      :disabled="!!disabled || submitting"
    />
    <el-button type="primary" native-type="submit" :disabled="!!disabled" :loading="submitting">
      导入
    </el-button>
    <span class="hint">
      {{ disabled ?? '接受 .xlsx 和 UTF-8 编码的 .csv，最多 5000 行、2 MB' }}
    </span>
  </form>
  <template v-if="rejected">
    <p role="alert" class="rejected">
      {{ rejected.name }} 有
      {{ rejected.errors.length }} 处错误，没有导入任何内容。请改正后重新选择文件。
    </p>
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

.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.rejected {
  font-size: 14px;
  color: var(--el-color-danger);
}
</style>
