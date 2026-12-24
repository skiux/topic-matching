<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { createBatch } from '@/api/batches'
import PageSection from '@/components/PageSection.vue'
import TimeInput from '@/components/TimeInput.vue'
import { useSubmit } from '@/utils/submit'

const router = useRouter()
const { submitting, errors, submit } = useSubmit()

const request = ref({
  name: '',
  dualSelectionRoundCount: 2,
  topicReviewStartAt: '',
})

function create() {
  return submit(async () => {
    const { id } = await createBatch(request.value)
    await router.replace({ name: 'batch', params: { id } })
  })
}
</script>

<template>
  <p class="hint"><RouterLink to="/">批次</RouterLink> / 新建批次</p>
  <h1>新建批次</h1>
  <PageSection>
    <el-form class="form" label-position="top" @submit.prevent="create">
      <el-form-item label="名称" :error="errors.name">
        <el-input v-model="request.name" maxlength="100" required />
      </el-form-item>
      <el-form-item label="双选轮数" :error="errors.dualSelectionRoundCount">
        <el-radio-group v-model="request.dualSelectionRoundCount">
          <el-radio v-for="n in 3" :key="n" :value="n">{{ n }}</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="出题与审核期的开始时间（北京时间）" :error="errors.topicReviewStartAt">
        <TimeInput v-model="request.topicReviewStartAt" />
      </el-form-item>
      <p class="hint">其余设置和各阶段的时间窗按默认值生成，建立后可以在批次页面调整。</p>
      <el-button type="primary" native-type="submit" :loading="submitting">建立批次</el-button>
    </el-form>
  </PageSection>
</template>

<style scoped>
.form {
  max-width: 480px;
}

.form .hint {
  margin-bottom: 16px;
}
</style>
