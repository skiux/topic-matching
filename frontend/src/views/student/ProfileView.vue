<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchStudentProfile, updateStudentProfile, type StudentProfile } from '@/api/profiles'
import { useSubmit } from '@/utils/submit'

const { submitting, errors, submit } = useSubmit()
/** As stored on the server */
const saved = ref<StudentProfile>()
const profile = ref('')

function show(data: StudentProfile) {
  saved.value = data
  profile.value = data.profile ?? ''
}

onMounted(async () => show(await fetchStudentProfile()))

function save() {
  return submit(async () => {
    show(await updateStudentProfile(profile.value.trim() || null))
    ElMessage.success('已保存')
  })
}
</script>

<template>
  <p><RouterLink to="/student">返回批次</RouterLink></p>
  <h1>个人资料</h1>
  <template v-if="saved">
    <p>{{ saved.studentNo }}，{{ saved.name }}，{{ saved.majorName }}，{{ saved.className }}</p>
    <el-form label-position="top" class="form" @submit.prevent="save">
      <el-form-item
        label="个人简介和技能（您申请的题目的指导教师可以看到）"
        :error="errors.profile"
      >
        <el-input v-model="profile" type="textarea" :rows="10" maxlength="2000" show-word-limit />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="submitting">保存</el-button>
    </el-form>
  </template>
</template>

<style scoped>
.form {
  max-width: 640px;
}
</style>
