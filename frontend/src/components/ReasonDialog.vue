<script setup lang="ts">
import { ref } from 'vue'
import { useSubmit } from '@/utils/submit'

/** A form for a change that needs a reason; the slot takes its other fields */
const { request } = defineProps<{
  title: string
  request: (reason: string) => Promise<void>
  /** Whether one of the other fields is still missing */
  incomplete?: boolean
}>()
const emit = defineEmits<{ close: [] }>()

const { submitting, errors, submit } = useSubmit()
const reason = ref('')

function save() {
  return submit(async () => {
    await request(reason.value)
    emit('close')
  })
}
</script>

<template>
  <el-dialog
    :model-value="true"
    :title="title"
    width="480px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <el-form label-position="top" @submit.prevent="save">
      <slot :errors="errors" />
      <el-form-item label="原因" :error="errors.reason">
        <el-input v-model="reason" type="textarea" maxlength="500" show-word-limit required />
      </el-form-item>
      <el-button type="primary" native-type="submit" :disabled="incomplete" :loading="submitting">
        提交
      </el-button>
      <el-button @click="emit('close')">取消</el-button>
    </el-form>
  </el-dialog>
</template>
