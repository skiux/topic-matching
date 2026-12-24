<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { addParticipant } from '@/api/participants'
import ReasonDialog from './ReasonDialog.vue'

const { batchId, reload } = defineProps<{ batchId: number; reload: () => Promise<void> }>()
defineEmits<{ close: [] }>()

const studentNo = ref('')

async function save(reason: string) {
  const request = { studentNo: studentNo.value.trim(), reason }
  // The list behind the dialog need not show the student, because it has pages and filters
  if (await addParticipant(batchId, request, reload)) ElMessage.success('学生已加入参与名单')
  else ElMessage.info('学生已在参与名单中，没有变化')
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
