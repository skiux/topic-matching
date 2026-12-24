<script setup lang="ts">
import { ref } from 'vue'
import { reviewTopic, type ReviewRequest } from '@/api/topics'
import { useSubmit } from '@/utils/submit'

const { topicId, reload } = defineProps<{ topicId: number; reload: () => Promise<void> }>()

const { submitting, errors, submit } = useSubmit()
const comment = ref('')

function review(decision: ReviewRequest['decision']) {
  return submit(async () => {
    const request = { decision, comment: comment.value.trim() || undefined }
    await reviewTopic(topicId, request, reload)
    await reload()
  })
}
</script>

<template>
  <el-form label-position="top" @submit.prevent>
    <el-form-item label="审核意见（可以不填）" :error="errors.comment">
      <el-input v-model="comment" type="textarea" :rows="3" maxlength="500" show-word-limit />
    </el-form-item>
    <el-button type="primary" :disabled="submitting" @click="review('APPROVE')">通过</el-button>
    <el-button :disabled="submitting" @click="review('RETURN')">退回</el-button>
  </el-form>
</template>

<style scoped>
.el-form {
  max-width: 640px;
}
</style>
