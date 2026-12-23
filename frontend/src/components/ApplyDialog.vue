<script setup lang="ts">
import { ref } from 'vue'
import { submitApplication } from '@/api/studentApplications'
import type { StudentTopic } from '@/api/studentTopics'
import { useSubmit } from '@/utils/submit'

const { roundId, topic, reload } = defineProps<{
  roundId: number
  topic: StudentTopic
  reload: () => Promise<void>
}>()
const emit = defineEmits<{ close: [] }>()

const { submitting, errors, submit } = useSubmit()
const reason = ref('')

/** Also after a conflict: the page behind the dialog then shows why the topic cannot be chosen */
function finish() {
  emit('close')
  return reload()
}

function apply() {
  return submit(async () => {
    const applyReason = reason.value.trim() || null
    await submitApplication({ roundId, topicId: topic.id, applyReason }, finish)
    await finish()
  })
}
</script>

<template>
  <el-dialog
    :model-value="true"
    :title="`填报：${topic.title}`"
    width="480px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <el-form label-position="top" @submit.prevent="apply">
      <el-form-item label="申请理由（可以不填）" :error="errors.applyReason">
        <el-input v-model="reason" type="textarea" :rows="4" maxlength="500" show-word-limit />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="submitting">提交</el-button>
      <el-button @click="emit('close')">取消</el-button>
    </el-form>
  </el-dialog>
</template>
