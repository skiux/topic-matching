<script setup lang="ts">
import { ref } from 'vue'
import { addParticipant } from '@/api/participants'
import ReasonDialog from './ReasonDialog.vue'

const { batchId, reload } = defineProps<{ batchId: number; reload: () => Promise<void> }>()
defineEmits<{ close: [] }>()

const studentNo = ref('')

async function save(reason: string) {
  await addParticipant(batchId, { studentNo: studentNo.value.trim(), reason }, reload)
  await reload()
}
</script>

<template>
  <ReasonDialog v-slot="{ errors }" title="补充学生" :request="save" @close="$emit('close')">
    <el-form-item label="学号" :error="errors.studentNo">
      <el-input v-model="studentNo" maxlength="50" required autocomplete="off" />
    </el-form-item>
  </ReasonDialog>
</template>
