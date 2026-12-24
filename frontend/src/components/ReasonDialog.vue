<script setup lang="ts">
import { ref } from 'vue'
import { useSubmit } from '@/utils/submit'

/** A form for a change that needs a reason; the slot takes its other fields */
const { request } = defineProps<{
  title: string
  request: (reason: string) => Promise<void>
  /** Whether one of the other fields is still missing */
  incomplete?: boolean
  /** The text of the button, which is red then, for a change that takes something away */
  danger?: string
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
    width="520px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <el-form id="reason-form" label-position="top" @submit.prevent="save">
      <slot :errors="errors" />
      <el-form-item label="原因" :error="errors.reason">
        <el-input v-model="reason" type="textarea" maxlength="500" show-word-limit required />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="submitting" @click="emit('close')">取消</el-button>
      <el-button
        :type="danger ? 'danger' : 'primary'"
        native-type="submit"
        form="reason-form"
        :disabled="incomplete"
        :loading="submitting"
      >
        {{ danger ?? '提交' }}
      </el-button>
    </template>
  </el-dialog>
</template>
