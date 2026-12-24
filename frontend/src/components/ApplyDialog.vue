<script setup lang="ts">
import { ref } from 'vue'
import { submitApplication } from '@/api/studentApplications'
import type { CurrentRound, StudentTopic } from '@/api/studentTopics'
import { isAllocation } from '@/utils/studentTopic'
import { useSubmit } from '@/utils/submit'

const { round, topic, reload } = defineProps<{
  round: CurrentRound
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
    await submitApplication({ roundId: round.id, topicId: topic.id, applyReason }, finish)
    await finish()
  })
}
</script>

<template>
  <el-dialog
    :model-value="true"
    :title="`填报：${topic.title}`"
    width="520px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <el-form id="apply-form" label-position="top" @submit.prevent="apply">
      <!-- Teachers do not see preferences for the allocation -->
      <p v-if="isAllocation(round)">提交后可以在“我的志愿”中调整顺序或撤回。</p>
      <el-form-item v-else label="申请理由（可以不填）" :error="errors.applyReason">
        <el-input v-model="reason" type="textarea" :rows="4" maxlength="500" show-word-limit />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="submitting" @click="emit('close')">取消</el-button>
      <el-button type="primary" native-type="submit" form="apply-form" :loading="submitting"
        >提交</el-button
      >
    </template>
  </el-dialog>
</template>
