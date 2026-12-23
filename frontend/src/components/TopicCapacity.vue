<script setup lang="ts">
import { ref, watch } from 'vue'
import { updateTopicCapacity, type TopicQuotas } from '@/api/quotas'
import { useSubmit } from '@/utils/submit'

const { quotas, reload } = defineProps<{
  quotas: TopicQuotas
  /** Why the capacity cannot be changed at present */
  frozen?: string
  reload: () => Promise<void>
}>()

const { submitting, errors, submit } = useSubmit()
const capacity = ref<number | null>(quotas.capacity)
watch(
  () => quotas.capacity,
  (saved) => (capacity.value = saved),
)

function save() {
  return submit(async () => {
    await updateTopicCapacity(quotas.topicId, capacity.value!, reload)
    await reload()
  })
}
</script>

<template>
  <p class="hint">
    已占用
    {{
      quotas.occupied
    }}。容量不能低于已占用的数量，同一教师有效题目的容量之和不能超过教师名额；轮次进行中只能调增。
  </p>
  <el-form inline @submit.prevent="save">
    <el-form-item label="容量" :error="errors.capacity">
      <el-input-number v-model="capacity" :min="1" :precision="0" :disabled="!!frozen" />
    </el-form-item>
    <el-form-item>
      <span v-if="frozen" class="hint">{{ frozen }}</span>
      <el-button
        v-else
        native-type="submit"
        :disabled="!capacity || capacity === quotas.capacity"
        :loading="submitting"
      >
        保存容量
      </el-button>
    </el-form-item>
  </el-form>
</template>

<style scoped>
.hint {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
