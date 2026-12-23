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
      <el-input v-model="comment" type="textarea" maxlength="500" show-word-limit />
    </el-form-item>
    <p>教师可以看到审核意见；题目发布后，学生也可以看到。</p>
    <el-button type="primary" :disabled="submitting" @click="review('APPROVE')">通过</el-button>
    <el-button type="warning" :disabled="submitting" @click="review('RETURN')">退回</el-button>
  </el-form>
</template>

<style scoped>
p {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
