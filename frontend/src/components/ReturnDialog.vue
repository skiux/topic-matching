<script setup lang="ts">
import { ref } from 'vue'
import { returnApplication, type TeacherApplication } from '@/api/teacherApplications'
import { useSubmit } from '@/utils/submit'

/** The teacher returns an application and can tell the student why (FR-10) */
const { application, reload } = defineProps<{
  application: TeacherApplication
  reload: () => Promise<void>
}>()
const emit = defineEmits<{ close: [] }>()

const { submitting, errors, submit } = useSubmit()
const reason = ref('')

/** Also after a conflict, because the application cannot be returned any more then */
async function finish() {
  emit('close')
  await reload()
}

function save() {
  return submit(async () => {
    await returnApplication(application.id, reason.value.trim() || null, finish)
    await finish()
  })
}
</script>

<template>
  <el-dialog
    :model-value="true"
    :title="`退回申请：${application.studentNo} ${application.studentName}`"
    width="520px"
    :close-on-click-modal="false"
    @update:model-value="emit('close')"
  >
    <el-alert
      type="warning"
      show-icon
      :closable="false"
      :title="`退回后不能撤销，该学生在本批次中不能再报题目“${application.topicTitle}”。`"
    />
    <el-form id="return-form" label-position="top" class="form" @submit.prevent="save">
      <el-form-item label="理由（可以不填，学生可以看到）" :error="errors.reason">
        <el-input v-model="reason" type="textarea" :rows="4" maxlength="500" show-word-limit />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="submitting" @click="emit('close')">取消</el-button>
      <el-button type="danger" native-type="submit" form="return-form" :loading="submitting">
        确认退回
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.form {
  margin-top: 16px;
}
</style>
