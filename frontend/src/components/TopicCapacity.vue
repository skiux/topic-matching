<script setup lang="ts">
import { ref, watch } from 'vue'
import { updateTopicCapacity, type TopicQuotas } from '@/api/quotas'
import { useSubmit } from '@/utils/submit'
import StatList from './StatList.vue'

const { quotas, reload } = defineProps<{
  quotas: TopicQuotas
  disabled: boolean
  reload: () => Promise<void>
}>()

const { submitting, errors, submit } = useSubmit()
const capacity = ref(quotas.capacity)
watch(
  () => quotas.capacity,
  (saved) => (capacity.value = saved),
)
// An error is about the former value
watch(capacity, () => (errors.value = {}))

function save() {
  return submit(async () => {
    await updateTopicCapacity(quotas.topicId, capacity.value, reload)
    await reload()
  })
}
</script>

<template>
  <StatList
    :items="[
      { label: '已占用', value: quotas.occupied },
      { label: '余量', value: quotas.capacity - quotas.occupied },
    ]"
  />
  <el-form inline @submit.prevent="save">
    <el-form-item label="容量" :error="errors.capacity">
      <el-input-number
        v-model="capacity"
        :min="1"
        :precision="0"
        :value-on-clear="quotas.capacity"
        :disabled="disabled"
      />
    </el-form-item>
    <el-form-item v-if="!disabled">
      <el-button
        native-type="submit"
        :disabled="capacity === quotas.capacity"
        :loading="submitting"
      >
        保存容量
      </el-button>
    </el-form-item>
  </el-form>
</template>
